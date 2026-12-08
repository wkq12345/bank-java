package com.bankjava.risk;

import com.bankjava.audit.AuditLog;
import com.bankjava.config.BankProblem;
import com.bankjava.notification.TransactionPostedEvent;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RiskReview {
    private static final BigDecimal LIMIT = new BigDecimal("1000.00");
    private final JdbcClient jdbc;
    private final AuditLog audit;

    public RiskReview(JdbcClient jdbc, AuditLog audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public void evaluate(TransactionPostedEvent event) {
        jdbc.sql("""
                INSERT INTO risk_case (transaction_id, rule_code, rule_version)
                SELECT id, 'HIGH_SIMULATED_AMOUNT', 1 FROM bank_transaction
                WHERE id = ? AND amount >= ? AND operation <> 'REVERSAL'
                ON CONFLICT (transaction_id, rule_code, rule_version) DO NOTHING
                """).params(event.transactionId(), LIMIT).update();
    }

    public List<Case> list() {
        return jdbc.sql("""
                SELECT id, transaction_id, rule_code, rule_version, status, created_at, reviewed_by, review_reason
                FROM risk_case ORDER BY created_at DESC, id DESC LIMIT 100
                """).query(Case.class).list();
    }

    @Transactional
    public void review(UUID actor, UUID id, Status status, String reason) {
        if (status == Status.OPEN) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_DISPOSITION", "Choose a review disposition.");
        }
        int updated = jdbc.sql("""
                UPDATE risk_case SET status = ?, reviewed_by = ?, review_reason = ?
                WHERE id = ? AND status IN ('OPEN', 'ESCALATED')
                """).params(status.name(), actor, reason.strip(), id).update();
        if (updated == 0) {
            throw new BankProblem(HttpStatus.CONFLICT, "CASE_NOT_OPEN", "The case is unavailable for review.");
        }
        audit.record(actor, "RISK_" + status.name(), id, reason.strip());
    }

    public enum Status { OPEN, REVIEWED, DISMISSED, ESCALATED }

    public record Case(UUID id, UUID transactionId, String ruleCode, int ruleVersion, Status status,
            OffsetDateTime createdAt, UUID reviewedBy, String reviewReason) {
    }
}
