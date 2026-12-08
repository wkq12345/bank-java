# M2 Core Banking and Ledger

M2 implements synthetic customer profiles, account opening and reads, virtual deposits and withdrawals, transfers, filtered transaction history and balance reconciliation. The accounting currency is MYR. New accounts start at zero. The system clearing ledger supplies the opposing entry for virtual deposits and withdrawals.

## Implementation layout

| Location | Responsibility |
|---|---|
| `backend/src/main/java/com/bankjava/customer/` | Profile lookup and save by internal UUID |
| `backend/src/main/java/com/bankjava/account/` | Account ownership, opening, balance reads, destination lookup and lock adapter |
| `backend/src/main/java/com/bankjava/transaction/` | Money validation, posting orchestration, history and banking controller |
| `backend/src/main/java/com/bankjava/ledger/` | Invocation of the PostgreSQL posting boundary |
| `backend/src/main/java/com/bankjava/reconciliation/` | Snapshot-based balance and journal verification |
| `backend/src/main/resources/db/migration/V2__core_banking.sql` | Financial schema, functions, role grants and immutability |
| `backend/src/test/java/com/bankjava/` | Core banking and foundation tests, and disposable PostgreSQL setup |
| `deploy/compose/` | Local database and creation of the restricted runtime role |

## Trace a transfer

1. The Spring Security filter chain requires an authenticated principal. Spring MVC converts UUIDs and validates the transfer request. The controller uses the principal UUID as the owner. A numeric JSON amount is rejected so an amount never passes through a floating-point conversion.
2. `TransactionService.transfer` parses the decimal text into a `BigDecimal` with two decimal places and no rounding. Inside a Spring transaction it confirms the caller owns the source, resolves the destination by public transfer reference and rejects transfers to the same account.
3. PostgreSQL locks the affected account rows in UUID order. The service rereads state under those locks and checks eligibility, duplicate reference, funds and maximum balance. The database uses independent checks to prevent invalid writes.
4. `LedgerPosting` invokes `post_bank_transaction` through Spring's `JdbcClient`. The SQL function inserts the operation, applies balance deltas and inserts one journal with equal debit and credit entries. It runs in the Java transaction. A write failure rolls everything back. The client reference doubles as the transaction and journal ID. The primary key arbitrates concurrent submissions even when their account sets differ.
5. History queries show only transactions involving an owned account. They order by timestamp and UUID, filter by account, type and date range, and return a continuation cursor. The reconciliation service opens one read-only repeatable-read snapshot to compare projections and entries and verify the ledger pair against each operation.

## Java and Spring decisions

- Constructor injection makes module dependencies visible. Records carry query results, requests and reports. Enums represent finite operation and account states. A record requires explicit type choices for timestamps and decimal values, which do not depend on the HTTP JSON serializer.
- `JdbcClient` uses named and positional bound parameters, typed mapping and `Optional` for absent rows. It keeps lock and posting SQL explicit and participates in the same Spring transaction infrastructure as the existing JPA health path.
- Services call across Spring bean boundaries so `@Transactional` is applied by the proxy. A connection holds row locks until commit or rollback. The concurrency tests use Java executors and a barrier to start separate operations, each with its own transaction.
- The PostgreSQL routine is a persistence boundary. Java decides whether a business operation is allowed. SQL controls the permitted write shape and checks amounts, account references, immutability and journal presence. The runtime role can read tables and call the functions without direct financial write privileges. Security-definer functions use a fixed search path and qualified tables.
- The M2 schema shares one UUID across a posted transaction and its journal. It represents the single MYR currency implicitly in financial rows. The broader ERD includes per-row currencies and payment fields for later milestones.

## Run and verify locally

See [Local development](local-development.md) for the current Compose, Maven and React commands.

## Acceptance checks

| Scope | Evidence |
|---|---|
| Profiles, accounts and owner isolation | MockMvc creates a profile and account, reads a balance, and verifies denial for an unrelated customer or a missing CSRF token. |
| Deposits, withdrawals, transfers and history | The suite verifies all three operations, system clearing entries, account totals, filtered history and cursor continuation. |
| Rejection and rollback | Invalid exact amounts, currency, self-transfers and insufficient funds leave no posted transaction. An injected credit overflow after the tentative debit rolls back the debit and leaves no journal. |
| Concurrency and references | Parallel withdrawals cannot overdraw. Opposite transfers complete under stable lock ordering. Two concurrent deposits on different accounts sharing one reference produce one journal. |
| Journal and projection integrity | Reconciliation checks entries against all postings, detects test-only projection drift and holds its view across a concurrent commit. PostgreSQL blocks direct runtime mutations and rejects changes to posted entries via triggers. |

Maven Wrapper `verify` passed all 11 backend tests on native PostgreSQL 17.12, with zero failures, errors or skips. Flyway applied V1 and V2 on the initial fresh database and subsequently validated both migration checksums. Hibernate still validates the existing JPA mapping at startup. The packaged JAR started with separate database credentials, served MYR health and transfer OpenAPI, and returned 403 on anonymous account access. Both frontend tests and the React production build passed. The Compose configuration validated and its runtime-role helper ran against native PostgreSQL.

Reconciliation reports are returned by the Java service. Persisted reports, monitoring views and scheduling are M6 work. Authentication is M3 work, so the browser currently remains the status page and the banking flows are exercised through the tests. Request replay via an idempotency key is M4 work. Docker's local engine was unavailable, so Compose startup and Testcontainers remain unverified here.
