# M4 Transaction Reliability

Money requests now require an `Idempotency-Key` of 1–128 letters, digits, dots, underscores, tildes or hyphens. Reuse the same key and operation reference when retrying a request whose outcome is unclear. Keep the same amount, accounts and currency. Equivalent decimal strings such as `12.0` and `12.00` have the same fingerprint.

Spring opens a READ COMMITTED transaction. PostgreSQL's unique key serializes concurrent reservations for the same owner and operation. The financial posting, accounting journal, audit event and saved result reference commit in that transaction. If posting fails, the key reservation rolls back and can be retried. A matching committed retry reads the original immutable posting and returns the same response and location. Changing the body on the same key returns `409 IDEMPOTENCY_CONFLICT`. A bounded lock wait returns `409 POSTING_BUSY`, with retry on the same key. Distinct keys reusing the operation reference still receive `409 DUPLICATE_REFERENCE`.

## Optimistic and pessimistic locking

Posting takes pessimistic row locks before reading a balance that could change. Account label edits use optimistic concurrency. Read the account's latest `version` and pass it with the `label` in `PATCH /api/v1/accounts/{id}`. A stale version returns `409 STALE_ACCOUNT_VERSION`. The database increments the version after any account update, including posting and freeze. The caller can reread before editing again.

## Payment lifecycle

`PaymentStatus` permits `PENDING → POSTED`, `PENDING → REJECTED` and `POSTED → REVERSED`. Terminal states reject further transitions. M6 uses this state machine for merchant payment posting and compensating reversals.

## Verify

Use the [PostgreSQL startup and Maven Wrapper commands](m2-core-banking.md). The M4 suite exercises concurrent retries, identical replay, conflicting payloads, rollback of failed reservations, and stale account versions. The payment state tests cover valid and prohibited transitions. The previously verified concurrency and ledger invariants still apply.

Maven Wrapper passed 17 backend tests on PostgreSQL 17.12 at the M4 gate. A separate PostgreSQL restart confirmed the committed operation references and idempotency results survived.
