# M5 Event Delivery

Each successful posting writes an outbox event in the same SQL transaction as the journal and balances. The event records an immutable ID, schema version, transaction and correlation references, occurrence time and recipient UUIDs. It carries no personal profile data.

When `FINCORE_KAFKA_ENABLED=true`, the relay claims short batches using PostgreSQL row locks with `SKIP LOCKED`. Each claim has a lease. The relay publishes outside the claim transaction and marks the row sent only after Kafka acknowledges it. A disconnected broker or process crash leaves the row available for retry or lease recovery. Retry delay is bounded. The broker may receive a duplicate after a crash between acknowledgement and saving the published timestamp.

The notification consumer inserts its receipt and inbox items in the same transaction. A unique consumer/event key gives one durable effect for repeated events. The consumer verifies recipient participation in the posted transaction before inserting. It handles supported schema versions, retries failures and routes exhausted events to `fincore.transactions.v1.DLT`. To replay after diagnosing the failure, republish the corrected payload with the same event ID and partition key. The operations-only `GET /api/v1/admin/events` reports unpublished count and oldest age.

Customers read `GET /api/v1/notifications` with optional `before=<last notification ID>` for earlier entries and mark an item read via `PUT /api/v1/notifications/{id}/read`. Repeated mark-read calls preserve the original read timestamp.

## Run and verify locally

The [Apache Kafka 4.4.0](https://kafka.apache.org/community/downloads/) project distribution matches the Spring Boot BOM's client version. The loopback KRaft configuration is in `deploy/kafka/local.properties`. Its log directory is under ignored project-local tool storage. Use a verified Kafka distribution and Java 21.

```powershell
$tools = (Resolve-Path .tooling).Path
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$kafka = "$tools\kafka_2.13-4.4.0"
$classpath = "$kafka\libs\*"
$config = (Resolve-Path deploy/kafka/local.properties).Path
# Only on a new log directory
$clusterId = & $java -cp $classpath org.apache.kafka.tools.StorageTool random-uuid
& $java -cp $classpath org.apache.kafka.tools.StorageTool format -t $clusterId -c $config
& $java -cp $classpath kafka.Kafka $config
```

Start Spring as in the [M3 setup guide](m3-security.md) with `FINCORE_KAFKA_ENABLED=true`. The default bootstrap address is `127.0.0.1:9092`. This single loopback broker is for development.

Run the [M2 PostgreSQL-backed Maven verification](m2-core-banking.md) with `FINCORE_TEST_KAFKA=true` and a running broker to include the live delivery and dead-letter check. The regular suite verifies that posting works with the relay off and that redelivery produces one inbox item.

Maven Wrapper passed all 19 tests on PostgreSQL 17.12 and native Kafka 4.4.0. The live tests confirmed duplicate suppression and dead-letter delivery. A separate database check confirmed that a queued event from the broker-offline run was published and received after startup.
