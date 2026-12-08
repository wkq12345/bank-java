package com.bankjava.account;

import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;
import com.bankjava.customer.CustomerService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final JdbcClient jdbc;
    private final CustomerService customers;
    private final AuditLog audit;

    public AccountService(JdbcClient jdbc, CustomerService customers, AuditLog audit) {
        this.jdbc = jdbc;
        this.customers = customers;
        this.audit = audit;
    }

    @Transactional
    public Account open(UUID owner) {
        customers.find(owner).orElseThrow(BankProblem::notFound);
        UUID id = UUID.randomUUID();
        jdbc.sql("SELECT public.open_bank_account(?, ?, ?)")
                .params(id, owner, UUID.randomUUID()).query(UUID.class).single();
        audit.record(owner, "ACCOUNT_OPENED", id);
        return requireOwned(owner, id);
    }

    @Transactional
    public Account freeze(UUID owner, UUID id) {
        requireOwned(owner, id);
        boolean changed = jdbc.sql("SELECT public.freeze_bank_account(?, ?)")
                .params(id, owner).query(Boolean.class).single();
        Account account = requireOwned(owner, id);
        if (account.status() == Status.CLOSED) {
            throw new BankProblem(org.springframework.http.HttpStatus.CONFLICT, "ACCOUNT_INACTIVE",
                    "A closed account cannot be frozen.");
        }
        if (changed) {
            audit.record(owner, "ACCOUNT_FROZEN", id);
        }
        return account;
    }

    public Account requireOwned(UUID owner, UUID id) {
        return jdbc.sql("""
                SELECT id, customer_id, transfer_reference, status, balance, label, version
                FROM bank_account WHERE id = ? AND customer_id = ?
                """).params(id, owner).query(Account.class).optional().orElseThrow(BankProblem::notFound);
    }

    public Optional<Account> read(UUID id) {
        return jdbc.sql("""
                SELECT id, customer_id, transfer_reference, status, balance, label, version
                FROM bank_account WHERE id = ?
                """)
                .param(id).query(Account.class).optional();
    }

    @Transactional
    public Account rename(UUID owner, UUID id, long version, String label) {
        requireOwned(owner, id);
        boolean updated = jdbc.sql("SELECT public.rename_bank_account(?, ?, ?, ?)")
                .params(id, owner, version, label.strip()).query(Boolean.class).single();
        if (!updated) {
            throw new BankProblem(org.springframework.http.HttpStatus.CONFLICT, "STALE_ACCOUNT_VERSION",
                    "Reload the account and try again.");
        }
        audit.record(owner, "ACCOUNT_RENAMED", id);
        return requireOwned(owner, id);
    }

    public UUID resolveTransferReference(UUID reference) {
        return jdbc.sql("SELECT id FROM bank_account WHERE transfer_reference = ?")
                .param(reference).query(UUID.class).optional().orElseThrow(BankProblem::notFound);
    }

    public List<Account> list(UUID owner) {
        return jdbc.sql("""
                SELECT id, customer_id, transfer_reference, status, balance, label, version
                FROM bank_account WHERE customer_id = ? ORDER BY id
                """).param(owner).query(Account.class).list();
    }

    public void lock(UUID debit, UUID credit) {
        jdbc.sql("SELECT public.lock_bank_accounts(?, ?)")
                .param(debit).param(credit).query(Integer.class).single();
    }

    public record Account(UUID id, UUID customerId, UUID transferReference, Status status, BigDecimal balance,
            String label, long version) {
    }

    public enum Status { ACTIVE, FROZEN, CLOSED }
}
