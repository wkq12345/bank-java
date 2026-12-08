package com.bankjava.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TransactionPostedEvent(UUID eventId, int schemaVersion, String type, UUID transactionId,
        UUID correlationId, Instant occurredAt, List<UUID> recipients) {
    public static final String TYPE = "transaction.posted";
}
