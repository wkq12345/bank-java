# Milestones and verification

## Dependencies and acceptance gates

Each exit criterion must have reproducible evidence. Local milestones can proceed without intermediate approval. AWS provisioning and hosting costs require separate approval.

| Milestone | Depends on | Proposed exit criterion |
|---|---|---|
| M0 | Brief and workspace conventions | Approved scope, modular monolith, simulated MYR, double-entry accounting, PostgreSQL posting boundary and milestone gates. |
| M1 | M0 approval and Java/Node toolchains | Spring Boot boots and applies Flyway on fresh PostgreSQL. Hibernate validates schema. Maven tests and a React production build pass. Integration tests verify problem details, validation and OpenAPI generation. |
| M2 | M1 | Customer/accounts, deposit, withdrawal and transfer run locally. Every committed move balances. Insufficient funds and injected failure preserve database state. History and reconciliation match known fixture results. Negative balances and partial journals are absent in concurrency smoke tests. |
| M3 | M2 | Registration, login and logout work end to end. Role, ownership, disabled identity, invalid token and freeze checks demonstrate denial. Audit records preserve valid actor and reason. |
| M4 | M3 | Concurrent and repeated commands preserve balances, completed outcomes survive restart, and lost responses replay safely. Invalid payment transitions fail. Payment lifecycle tests cover processing, terminal rejection and reversal eligibility before the administrative feature is exposed. |
| M5 | M4 | Committed postings survive Kafka outage with recoverable outbox rows. Duplicate input yields a single notification. Retry and dead-letter replay are observable and bounded. |
| M6 | M5 | Simulated merchant payments, full reversals, risk review, scheduled reconciliation, statements and administration work across authorized roles. Reversal links and compensating journals reconcile. |
| M7 | M6 and topology approval if extracting | Evaluate deployability, ownership, fault isolation and operational cost using evidence. Record decision. If approved, validate migration, private data ownership, gateway routing, traces and partial failures for the extracted module. |
| M8 | M7 decision and hosting approval | Compose and CI smoke checks, Terraform plan and approved AWS demo deployment, metrics, restore drill, k6 baseline/stress tests and security checks. Record actual results, failures and environmental limits. |
| M9 | M8 | Publish verified portfolio documentation, architecture, API/ERD, ADRs, test and benchmark reports, recovery demos and achievements traceable to evidence. |

## Requirements and test case matrix

Use JUnit for monetary, risk and lifecycle logic, Mockito for external boundaries, PostgreSQL Testcontainers for migrations and transactions, Kafka Testcontainers for recovery, API contract assertions against OpenAPI, Vitest for UI state, Playwright for critical browser journeys, and k6 for capacity. Use multiple independent database connections and coordinated thread starts in concurrency tests. Assert both application responses and durable database state.

| Cases | Requirements | Checks and earliest gate |
|---|---|---|
| T01 | FC-02, FC-03, FC-12 | M2 real DB. Insufficient balance rejects command and leaves balances, journals and entries unchanged. Reject invalid precision, currency and self-transfer. |
| T02 | FC-03, FC-06, FC-12 | M2 basic race and M4 expanded test. Parallel withdrawals from the same account never overdraw. Run opposite-direction transfers and freeze-versus-post races. Assert total postings and balances. |
| T03 | FC-04, FC-12 | M4 with payment service harness. Concurrent duplicate payment keys yield one posting, changed payload conflicts, and retry after a lost response returns the original outcome. |
| T04 | FC-03, FC-12 | M2/M4 real DB. Inject failure after the first tentative write, verify complete rollback, and retry without orphan keys or journals. |
| T05 | FC-01, FC-02, FC-05–FC-11 | M3/M6 API and browser. Cross-customer reads/writes and incorrect roles are denied. Expired or wrong-audience tokens, disabled accounts, CSRF and unauthorized audit access fail. Verify staff mutations and freeze reasons. |
| T06 | FC-05, FC-12 | M5 broker/database test. Redeliver a Kafka event before and after a consumer restart. Verify one receipt and one durable inbox entry. |
| T07 | FC-12 | M5 broker/database test. Commit while Kafka is unavailable. Verify the persisted event survives restart and is delivered after recovery. Exercise relay crash after publish, consumer retries and dead-letter replay. |
| T08 | FC-05, FC-12 | M5 failure test. Stop or fault notification handling independently of financial posting. Confirm committed balance and journal, then recover notification backlog. |
| T09 | FC-04, FC-09, FC-12 | M6 real DB and portal. Reverse once, preserve original immutable rows, and verify opposite entries and updated balances. Test simultaneous reversals and credits to frozen or closed accounts under the approved policy. |
| T10 | FC-10, FC-12 | M2/M6 real DB. Detect an injected difference using a disposable fixture and compare a clean run, including a concurrent writer during reconciliation. Exercise the scheduled run. |
| T11 | FC-12 | M4/M8 environment test. Restart application and database with retained volumes after commit. Verify financial records, status and idempotency outcomes. |
| T12 | FC-12 | M8 restore into a disposable database. Compare committed record counts, balances, journal sums, ownership and reversal links and run end-to-end checks. Time the drill and compare recovery point with the backup policy. |
| T13 | FC-01, FC-02, FC-05, FC-08, FC-11 | M3–M6 contract, Vitest and Playwright. Cover registration, dashboard, documented error codes, filtered history and statement, notification state, risk review, accessibility and admin navigation. |
| T14 | FC-12 | M8 k6. Measure steady and stressed reads and postings on published resource/seed configuration. Record throughput, p95, unexpected failures, saturation, lag and post-run financial invariants. |
| T15 | FC-03, FC-10, FC-12 | M2 PostgreSQL. Verify debit/credit equality for every posted journal, each account against its ledger balance, immutable posted records under runtime credentials, unique operation references under concurrent inserts, matching simulator clearing entries for deposits and withdrawals, and consistent reconciliation across a concurrent commit. |

The provisionally approved benchmark uses 20 requests/sec for 15 minutes at 70% reads and 30% writes, p95 below 500 ms on reads and 800 ms on writes, under 1% unexpected errors, and zero financial invariant failures. Exercise hot accounts separately. Demo targets are RPO at most 24 hours and RTO at most 60 minutes. Report achievement only after reproducible measurement. AWS provisioning and hosting costs require explicit approval.

## M0 review decisions

| Decision | Proposal and consequence | Approval by |
|---|---|---|
| Money and account policy | Single simulated MYR currency, two decimals, no overdrafts or holds, reject postings to frozen accounts. If a reversal cannot post safely, keep the original payment posted and surface the reason for operator review. | M0/M2 |
| Accounting enforcement | Use a PostgreSQL posting routine with restricted rights plus Java domain validation. SQL adds some PostgreSQL coupling and independently enforces immutable journal boundaries. | M0/M2 |
| Authentication | Provider-based OIDC and same-origin server-side session. Confirm Keycloak or another provider, staff provisioning and MFA model. | M3 |
| Portal and risk scope | In-app notifications, CSV statements and review-only rules first. Consider rule-driven holds, partial reversals and additional notification channels only against a defined requirement. | M5/M6 |
| Distributed scope | Gate extraction and gateway on evidence. Notifications are the first candidate. | M7 |
| Hosting and performance | Approve AWS region, monthly spend, backup retention, benchmark workload and recovery targets before provisioning. | M8 |

## Execution results and coverage gaps

See the [portfolio evidence](m9-portfolio.md) and [deployment guide](m8-deployment.md) for verified results and remaining deployment checks.

## Review status

M7 retained the modular monolith. Local release evidence and AWS approval requirements are recorded in the M8 deployment guide.
