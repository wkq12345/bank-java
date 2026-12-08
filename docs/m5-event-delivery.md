# M5 Event Delivery

Each successful posting writes an outbox event in the same SQL transaction as the journal and balances. The event records an immutable ID, schema version, transaction and correlation references, occurrence time and recipient UUIDs. It carries no personal profile data.

When `BANK_JAVA_KAFKA_ENABLED=true`, the relay claims short batches using PostgreSQL row locks with `SKIP LOCKED`. Each claim has a lease. The relay publishes outside the claim transaction and marks the row sent only after Kafka acknowledges it. A disconnected broker or process crash leaves the row available for retry or lease recovery. Retry delay is bounded. The broker may receive a duplicate after a crash between acknowledgement and saving the published timestamp.

The notification consumer inserts its receipt and inbox items in the same transaction. A unique consumer/event key gives one durable effect for repeated events. The consumer verifies recipient participation in the posted transaction before inserting. It handles supported schema versions, retries failures and routes exhausted events to `bank-java.transactions.v1.DLT`. To replay after diagnosing the failure, republish the corrected payload with the same event ID and partition key. The operations-only `GET /api/v1/admin/events` reports unpublished count and oldest age.

Customers read `GET /api/v1/notifications` with optional `before=<last notification ID>` for earlier entries and mark an item read via `PUT /api/v1/notifications/{id}/read`. Repeated mark-read calls preserve the original read timestamp.

## Run and verify locally

Use [Local development](local-development.md) to start Kafka. For integration verification, set `BANK_JAVA_TEST_KAFKA=true` and point `BANK_JAVA_KAFKA_BOOTSTRAP` at a disposable broker before running Maven verification. The live test verifies delivery, duplicate suppression, and dead-letter handling.
