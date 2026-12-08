# M7 Deployment Boundary Decision

bank-java remains a modular monolith for the demo. Posting needs one PostgreSQL transaction across balances, accounting entries, audit, idempotency and the outbox. The Kafka outage test demonstrated that posting can continue while notification delivery is unavailable. The banking, payment and ledger modules currently have no measured scaling or release-cadence problem that a service boundary would solve.

Notifications remain the first extraction candidate. The consumer already has its own Kafka group and a durable consumer receipt. Before splitting it off, assign the consumer its own inbox and receipt database and replace its direct participation lookup with an explicit trusted event contract or an authorized upstream API. Use the published event ID to backfill and replay without creating duplicates.

Reassess after measuring peak outbox age, recovery from a stopped consumer, and the CPU and memory used by delivery relative to posting. An extraction should produce an improvement in recovery, scaling or deployment independence large enough to justify the extra database, contract lifecycle, tracing and operational cost. The gateway, cross-service traces and saga evaluation are conditional on a change to that topology.
