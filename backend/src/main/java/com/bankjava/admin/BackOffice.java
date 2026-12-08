package com.bankjava.admin;

import com.bankjava.account.AccountService;
import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BackOffice {
    private final JdbcClient jdbc;
    private final AuditLog audit;

    BackOffice(JdbcClient jdbc, AuditLog audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    List<Map<String, Object>> customers() {
        return jdbc.sql("""
                SELECT c.id, c.display_name, coalesce(i.active, false) AS active
                FROM customer c LEFT JOIN identity_link i ON i.id = c.id ORDER BY c.id LIMIT 100
                """).query().listOfRows();
    }

    List<Map<String, Object>> accounts() {
        return jdbc.sql("""
                SELECT id, customer_id, label, status, balance::text, version FROM bank_account ORDER BY id LIMIT 100
                """).query().listOfRows();
    }

    List<Map<String, Object>> transactions() {
        return jdbc.sql("""
                SELECT id, operation, amount::text, posted_at FROM bank_transaction
                ORDER BY posted_at DESC, id DESC LIMIT 100
                """).query().listOfRows();
    }

    List<Map<String, Object>> payments() {
        return jdbc.sql("""
                SELECT id, merchant_id, account_id, status, amount::text, reversal_id, created_at
                FROM merchant_payment ORDER BY created_at DESC, id DESC LIMIT 100
                """).query().listOfRows();
    }

    List<Map<String, Object>> auditEvents() {
        return jdbc.sql("""
                SELECT id, actor_id, action, target_id, occurred_at, reason
                FROM audit_event ORDER BY occurred_at DESC, id DESC LIMIT 100
                """).query().listOfRows();
    }

    @Transactional
    public void customerStatus(UUID actor, UUID id, boolean active, String reason) {
        if (!jdbc.sql("SELECT public.manage_customer_status(?, ?)").params(id, active).query(Boolean.class).single()) {
            throw BankProblem.notFound();
        }
        audit.record(actor, active ? "CUSTOMER_ENABLED" : "CUSTOMER_DISABLED", id, reason.strip());
    }

    @Transactional
    public void accountStatus(UUID actor, UUID id, AccountService.Status status, String reason) {
        if (!jdbc.sql("SELECT public.manage_account_status(?, ?)").params(id, status.name()).query(Boolean.class).single()) {
            throw new BankProblem(HttpStatus.CONFLICT, "INVALID_ACCOUNT_TRANSITION",
                    "The account cannot move to that status.");
        }
        audit.record(actor, "ACCOUNT_" + status.name(), id, reason.strip());
    }
}
