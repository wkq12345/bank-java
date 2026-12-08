package com.bankjava.notification;

import com.bankjava.config.BankProblem;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationInbox {
    private final JdbcClient jdbc;

    public NotificationInbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void accept(TransactionPostedEvent event) {
        int inserted = jdbc.sql("""
                INSERT INTO consumer_receipt (consumer_name, event_id) VALUES ('notification-inbox', ?)
                ON CONFLICT DO NOTHING
                """).param(event.eventId()).update();
        if (inserted == 0) {
            return;
        }
        for (UUID recipient : event.recipients()) {
            jdbc.sql("""
                    INSERT INTO notification (customer_id, event_id, transaction_id)
                    SELECT :recipient, :event, t.id FROM bank_transaction t WHERE t.id = :transaction
                        AND EXISTS (SELECT 1 FROM bank_account a WHERE a.customer_id = :recipient
                            AND a.id IN (t.debit_account_id, t.credit_account_id))
                    ON CONFLICT (customer_id, event_id) DO NOTHING
                    """).param("recipient", recipient).param("event", event.eventId())
                    .param("transaction", event.transactionId()).update();
        }
    }

    public List<Notification> list(UUID customer) {
        return list(customer, null);
    }

    public List<Notification> list(UUID customer, UUID before) {
        return jdbc.sql("""
                SELECT id, transaction_id, created_at, read_at FROM notification
                WHERE customer_id = :customer AND (CAST(:before AS uuid) IS NULL OR (created_at, id) <
                    (SELECT created_at, id FROM notification WHERE id = :before AND customer_id = :customer))
                ORDER BY created_at DESC, id DESC LIMIT 100
                """).param("customer", customer).param("before", before).query(Notification.class).list();
    }

    public void markRead(UUID customer, UUID notification) {
        int updated = jdbc.sql("""
                UPDATE notification SET read_at = coalesce(read_at, clock_timestamp())
                WHERE id = ? AND customer_id = ?
                """).params(notification, customer).update();
        if (updated == 0) {
            throw BankProblem.notFound();
        }
    }

    public record Notification(UUID id, UUID transactionId, OffsetDateTime createdAt, OffsetDateTime readAt) {
    }
}
