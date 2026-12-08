# Proposed architecture

```mermaid
flowchart LR
    Web["React customer and admin portal"] --> MVC["Spring MVC API and identity boundary"]
    MVC --> Core["Customer, Account, Transaction, Ledger, Payment"]
    Core --> PG[("PostgreSQL: balances, journals, audit, outbox")]
    MVC --> BackOffice["Risk, Reconciliation, Audit"]
    BackOffice --> PG
    PG --> Relay["M5: Outbox relay"]
    Relay --> Kafka["M5: Kafka"]
    Kafka --> Consumer["M5+: Notification and risk consumers"]
    Consumer --> PG
    MVC -. "M3: OIDC" .-> IdP["Standards-based identity provider"]
```

## Module ownership and dependencies

Each module owns its public application interface, DTOs and persistence. Call application interfaces across packages, pass IDs or immutable values, and keep repository use local to the owning module. Keep cross-module JPA associations out of entity mappings. Make dependencies acyclic and enforce package boundaries with a test. Database foreign keys across modules are appropriate inside the monolith.

| Module | Public responsibility | Dependencies |
|---|---|---|
| Identity | Authenticated principal and role mapping | OIDC provider |
| Customer | Customer profile and access status | Identity subject |
| Account | Account lifecycle, ownership and balance projection | Customer, Ledger account registration, Audit |
| Transaction | Money movement coordinator, history and idempotency | Account, Ledger, Audit |
| Ledger | Chart of accounts, balanced journal posting and ledger reads | PostgreSQL |
| Payment | Merchant catalogue, payment lifecycle and reversal orchestration | Transaction, Audit |
| Notification | Inbox, read state and consumer deduplication | Published event contracts |
| Risk | Rule evaluation and case review | Published events, Audit |
| Reconciliation | Read consistent snapshots and record discrepancies | Account and Ledger read interfaces, Audit |
| Audit | Append-only security and business-action records | PostgreSQL |

Within a module, the controller maps and validates DTOs, the application service handles authorization and transaction orchestration, the domain enforces business rules, and persistence adapters use Spring Data JPA or explicit SQL for locks and invariant enforcement. Prefer constructor injection, typed values and focused records. Stateless risk rules justify a Strategy. PostgreSQL, Kafka and OIDC clients justify Adapters. A factory is useful only where constructing a valid journal takes more than a named domain constructor.

## Decision records proposed at M0

**ADR-001 | Modular monolith.** Use one Spring Boot deployable and one PostgreSQL database through M6. Payment posting, account projection, journals, audit facts and outbox can commit together. M7 may extract notifications first if operational evidence supports it. A separately deployed service owns its data and consumes explicit contracts without cross-service SQL. Keep posting together and use a saga only for a real cross-service business workflow with compensation. Add a gateway and distributed tracing if the approved topology needs them.

**ADR-002 | Journal and balance projection.** Keep append-only accounting records and a transactionally maintained balance for each customer account. Reconciliation compares the two. Use read-only consistent snapshots for reconciliation and avoid changing the balance silently. See [database design](database.md).

M0 approved the modular monolith, MYR simulation, double-entry model and PostgreSQL posting boundary. Java owns authorization, business policy, payment state transitions and orchestration. SQL owns persistence constraints, locking, atomically recording the supplied posting, and protection of posted rows. Keep procedure bodies focused on these responsibilities.

**ADR-003 | Posting transaction and locks.** Begin at PostgreSQL READ COMMITTED. Reserve the idempotency key where enabled, lock any existing payment state row, then lock affected customer accounts in ascending immutable ID order. Revalidate ownership, balances and status under lock. Use one transaction to post, update projections and states, append audit and outbox records as applicable, and persist the idempotency outcome. Account status changes and closure serialize with posting through account-row locks. Use JPA optimistic versions for administrative metadata and explicitly scope any native updates so versions stay consistent. Deterministic lock order limits deadlocks. Use bounded retry in a fresh transaction for transient database conflicts when a command is idempotent. Business rejection and unknown commit outcomes require different handling. Establish minimum safe locking at M2 and expand concurrency and retry validation at M4.

**ADR-004 | Durable asynchronous delivery.** Start with a polling relay at M5. Claim small batches with a renewable or expiring lease using `FOR UPDATE SKIP LOCKED`, publish outside the database transaction and mark sent only after broker acknowledgement using the claim token. Allow recovery of expired claims. Duplicate delivery is expected after a publish/ack crash. Consumers commit a unique consumer/event receipt and their local side effect together before acknowledging the offset. Use bounded backoff and a dead-letter topic for exhausted or unprocessable events, with audited replay preserving the original event ID. Track outbox age, consumer lag and dead-letter volume. Event envelope carries event ID, type, schema version, aggregate ID, occurrence time and correlation ID. Partition by aggregate ID. Consumers must tolerate duplicate and out-of-order delivery when retries or multiple relay workers reorder events.

**ADR-005 | Identity and browser sessions.** Propose an OIDC provider and a same-origin Spring browser session with server-side tokens. See [security](security.md) for JWT validation, provisioning and access revocation.

## Planned repository layout

```text
bank-java/
  AGENTS.md
  docs/
    modules/
  backend/
    pom.xml
    .mvn/
    src/main/java/com/bankjava/
      config/
      identity/ customer/ account/ transaction/ ledger/
      payment/ notification/ risk/ reconciliation/ audit/
      # In feature packages as needed: api/ application/ domain/ persistence/
    src/main/resources/db/migration/
    src/test/java/com/bankjava/
  frontend/
    package.json
    src/app/
    src/features/
      auth/ dashboard/ accounts/ transfers/ payments/
      transactions/ statements/ notifications/ settings/ admin/
    src/shared/
    e2e/
  deploy/compose/
  infra/terraform/
  tests/load/
  .github/workflows/
```

Frontend features own routes, data access, page state and tests. Shared code contains accessible UI, API error handling and theme primitives. Root application wiring composes navigation and authorization-aware layouts. Introduce directories as milestones need them.
