package com.bankjava.payment;

import com.bankjava.account.AccountService;
import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;
import com.bankjava.ledger.LedgerPosting;
import com.bankjava.notification.Outbox;
import com.bankjava.transaction.IdempotentPosting;
import com.bankjava.transaction.Money;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private final JdbcClient jdbc;
    private final AccountService accounts;
    private final LedgerPosting ledger;
    private final AuditLog audit;
    private final Outbox outbox;

    public PaymentService(JdbcClient jdbc, AccountService accounts, LedgerPosting ledger, AuditLog audit, Outbox outbox) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.ledger = ledger;
        this.audit = audit;
        this.outbox = outbox;
    }

    public List<Merchant> merchants() {
        return jdbc.sql("SELECT id, display_name, active FROM merchant WHERE active ORDER BY display_name")
                .query(Merchant.class).list();
    }

    @Transactional
    public Payment pay(UUID owner, UUID reference, UUID accountId, UUID merchantId, String key,
            String amount, String currency) {
        IdempotentPosting.validateKey(key);
        BigDecimal value = Money.parse(amount, currency);
        accounts.requireOwned(owner, accountId);
        var merchant = jdbc.sql("SELECT id, display_name, active FROM merchant WHERE id = ?")
                .param(merchantId).query(Merchant.class).optional().orElseThrow(BankProblem::notFound);
        int inserted;
        try {
            inserted = jdbc.sql("""
                    INSERT INTO merchant_payment (id, owner_id, merchant_id, account_id, client_key, amount)
                    VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (owner_id, client_key) DO NOTHING
                    """).params(reference, owner, merchantId, accountId, key, value).update();
        } catch (DuplicateKeyException duplicate) {
            throw conflict("DUPLICATE_REFERENCE", "The payment reference is already in use.");
        }
        if (inserted == 0) {
            Payment existing = jdbc.sql("SELECT * FROM merchant_payment WHERE owner_id = ? AND client_key = ?")
                    .params(owner, key).query(Payment.class).single();
            if (!existing.id().equals(reference) || !existing.accountId().equals(accountId)
                    || !existing.merchantId().equals(merchantId) || existing.amount().compareTo(value) != 0) {
                throw conflict("IDEMPOTENCY_CONFLICT", "This key belongs to a different payment.");
            }
            return existing;
        }
        accounts.lock(accountId, null);
        var account = accounts.requireOwned(owner, accountId);
        String rejection = !merchant.active() ? "MERCHANT_INACTIVE"
                : account.status() != AccountService.Status.ACTIVE ? "ACCOUNT_INACTIVE"
                : account.balance().compareTo(value) < 0 ? "INSUFFICIENT_FUNDS" : null;
        if (rejection == null) {
            try {
                ledger.postPayment(reference, reference, false);
            } catch (DuplicateKeyException duplicate) {
                throw conflict("DUPLICATE_REFERENCE", "The operation reference is already in use.");
            }
            audit.record(owner, "PAYMENT_POSTED", reference);
            outbox.transactionPosted(reference, List.of(owner));
        }
        PaymentStatus next = PaymentStatus.PENDING.transitionTo(
                rejection == null ? PaymentStatus.POSTED : PaymentStatus.REJECTED);
        jdbc.sql("UPDATE merchant_payment SET status = ?, rejection_code = ? WHERE id = ?")
                .param(next.name()).param(rejection).param(reference).update();
        return find(owner, reference);
    }

    public Payment find(UUID owner, UUID id) {
        return jdbc.sql("SELECT * FROM merchant_payment WHERE id = ? AND owner_id = ?")
                .params(id, owner).query(Payment.class).optional().orElseThrow(BankProblem::notFound);
    }

    @Transactional
    public Payment reverse(UUID operator, UUID paymentId, UUID reference, String key, String reason) {
        IdempotentPosting.validateKey(key);
        String justification = reason.strip();
        Payment payment = jdbc.sql("SELECT * FROM merchant_payment WHERE id = ? FOR UPDATE")
                .param(paymentId).query(Payment.class).optional().orElseThrow(BankProblem::notFound);
        if (payment.status() == PaymentStatus.REVERSED && key.equals(payment.reversalKey())
                && reference.equals(payment.reversalId()) && justification.equals(payment.reversalReason())) {
            return payment;
        }
        PaymentStatus next = payment.status().transitionTo(PaymentStatus.REVERSED);
        if (reference.equals(payment.id())) {
            throw conflict("DUPLICATE_REFERENCE", "Use a new operation reference for the reversal.");
        }
        accounts.lock(null, payment.accountId());
        var account = accounts.requireOwned(payment.ownerId(), payment.accountId());
        if (account.status() != AccountService.Status.ACTIVE || account.balance().add(payment.amount()).compareTo(Money.MAX) > 0) {
            throw conflict("REVERSAL_BLOCKED", "The destination account cannot receive the reversal.");
        }
        try {
            ledger.postPayment(reference, paymentId, true);
        } catch (DuplicateKeyException duplicate) {
            throw conflict("DUPLICATE_REFERENCE", "The operation reference is already in use.");
        }
        jdbc.sql("""
                UPDATE merchant_payment SET status = ?, reversal_id = ?, reversal_key = ?, reversal_reason = ?
                WHERE id = ?
                """).params(next.name(), reference, key, justification, paymentId).update();
        audit.record(operator, "PAYMENT_REVERSED", reference, justification);
        outbox.transactionPosted(reference, List.of(payment.ownerId()));
        return find(payment.ownerId(), paymentId);
    }

    private static BankProblem conflict(String code, String detail) {
        return new BankProblem(HttpStatus.CONFLICT, code, detail);
    }

    public record Merchant(UUID id, String displayName, boolean active) {
    }

    public record Payment(UUID id, UUID ownerId, UUID merchantId, UUID accountId, BigDecimal amount, PaymentStatus status,
            String rejectionCode, UUID reversalId, String reversalKey, String reversalReason, OffsetDateTime createdAt) {
    }
}
