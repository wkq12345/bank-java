package com.bankjava.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class Outbox {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public Outbox(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void transactionPosted(UUID transactionId, List<UUID> recipients) {
        var event = new TransactionPostedEvent(UUID.randomUUID(), 1, TransactionPostedEvent.TYPE,
                transactionId, transactionId, Instant.now(), recipients);
        jdbc.sql("""
                INSERT INTO outbox_event (event_id, aggregate_id, payload)
                VALUES (?, ?, CAST(? AS jsonb))
                """).params(event.eventId(), transactionId, json.writeValueAsString(event)).update();
    }

    List<Claim> claim() {
        return jdbc.sql("""
                WITH ready AS (
                    SELECT event_id FROM outbox_event
                    WHERE published_at IS NULL AND next_attempt_at <= clock_timestamp()
                        AND (claim_expires_at IS NULL OR claim_expires_at <= clock_timestamp())
                    ORDER BY next_attempt_at, event_id LIMIT 8 FOR UPDATE SKIP LOCKED
                )
                UPDATE outbox_event event SET claim_token = gen_random_uuid(),
                    claim_expires_at = clock_timestamp() + interval '90 seconds', attempts = attempts + 1
                FROM ready WHERE event.event_id = ready.event_id
                RETURNING event.event_id, event.aggregate_id, event.claim_token, event.attempts, event.payload::text AS payload
                """).query(Claim.class).list();
    }

    void sent(Claim event) {
        jdbc.sql("""
                UPDATE outbox_event SET published_at = clock_timestamp(), claim_token = NULL, claim_expires_at = NULL
                WHERE event_id = ? AND claim_token = ?
                """).params(event.eventId(), event.claimToken()).update();
    }

    void retry(Claim event) {
        int seconds = 1 << Math.min(event.attempts(), 6);
        jdbc.sql("""
                UPDATE outbox_event SET next_attempt_at = clock_timestamp() + make_interval(secs => ?),
                    claim_token = NULL, claim_expires_at = NULL
                WHERE event_id = ? AND claim_token = ?
                """).params(seconds, event.eventId(), event.claimToken()).update();
    }

    public Pending pending() {
        return jdbc.sql("""
                SELECT count(*) AS unpublished,
                    coalesce(floor(extract(epoch FROM clock_timestamp() - min(occurred_at))), 0)::bigint AS oldest_seconds
                FROM outbox_event WHERE published_at IS NULL
                """).query(Pending.class).single();
    }

    record Claim(UUID eventId, UUID aggregateId, UUID claimToken, int attempts, String payload) {
    }

    public record Pending(long unpublished, long oldestSeconds) {
    }
}
