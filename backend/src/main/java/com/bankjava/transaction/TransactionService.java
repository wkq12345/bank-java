package com.bankjava.transaction;

import com.bankjava.account.AccountService;
import com.bankjava.account.AccountService.Account;
import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;
import com.bankjava.ledger.LedgerPosting;
import com.bankjava.notification.Outbox;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {
    private final AccountService accounts;
    private final LedgerPosting ledger;
    private final TransactionHistory history;
    private final AuditLog audit;
    private final Outbox outbox;

    public TransactionService(AccountService accounts, LedgerPosting ledger, TransactionHistory history, AuditLog audit,
            Outbox outbox) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.history = history;
        this.audit = audit;
        this.outbox = outbox;
    }

    @Transactional
    public TransactionHistory.Posted deposit(UUID owner, UUID account, UUID reference, String amount, String currency) {
        return post(owner, reference, TransactionHistory.Operation.DEPOSIT, null, account, Money.parse(amount, currency));
    }

    @Transactional
    public TransactionHistory.Posted withdraw(UUID owner, UUID account, UUID reference, String amount, String currency) {
        return post(owner, reference, TransactionHistory.Operation.WITHDRAWAL, account, null, Money.parse(amount, currency));
    }

    @Transactional
    public TransactionHistory.Posted transfer(UUID owner, UUID source, UUID destinationReference,
            UUID reference, String amount, String currency) {
        BigDecimal money = Money.parse(amount, currency);
        accounts.requireOwned(owner, source);
        UUID destination = accounts.resolveTransferReference(destinationReference);
        if (source.equals(destination)) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "SELF_TRANSFER", "Choose a different destination account.");
        }
        return post(owner, reference, TransactionHistory.Operation.TRANSFER, source, destination, money);
    }

    private TransactionHistory.Posted post(UUID owner, UUID reference, TransactionHistory.Operation operation,
            UUID debitId, UUID creditId, BigDecimal amount) {
        Objects.requireNonNull(reference, "operation reference");
        UUID ownedId = debitId == null ? creditId : debitId;
        accounts.requireOwned(owner, ownedId);
        accounts.lock(debitId, creditId);
        Account owned = accounts.requireOwned(owner, ownedId);
        if (history.exists(reference)) {
            throw duplicate();
        }
        Account debit = debitId == null ? null : owned;
        Account credit = creditId == null ? null : (debitId == null ? owned
                : accounts.read(creditId).orElseThrow(BankProblem::notFound));
        requireActive(debit);
        requireActive(credit);
        if (debit != null && debit.balance().compareTo(amount) < 0) {
            throw new BankProblem(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_FUNDS", "The account has insufficient funds.");
        }
        if (credit != null && credit.balance().add(amount).compareTo(Money.MAX) > 0) {
            throw new BankProblem(HttpStatus.UNPROCESSABLE_CONTENT, "BALANCE_LIMIT", "The destination balance would exceed its limit.");
        }
        try {
            ledger.post(reference, operation.name(), debitId, creditId, amount);
        } catch (DuplicateKeyException failure) {
            throw duplicate();
        }
        audit.record(owner, operation.name() + "_POSTED", reference);
        var recipients = credit != null && !credit.customerId().equals(owner)
                ? java.util.List.of(owner, credit.customerId()) : java.util.List.of(owner);
        outbox.transactionPosted(reference, recipients);
        return history.requireVisible(owner, reference);
    }

    private static void requireActive(Account account) {
        if (account != null && account.status() != AccountService.Status.ACTIVE) {
            throw new BankProblem(HttpStatus.CONFLICT, "ACCOUNT_INACTIVE", "An account is unavailable for posting.");
        }
    }

    private static BankProblem duplicate() {
        return new BankProblem(HttpStatus.CONFLICT, "DUPLICATE_REFERENCE", "The operation reference is already in use.");
    }
}
