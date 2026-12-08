# Transaction

M2 coordinates deposits, withdrawals, transfers and transaction history. Lock affected accounts in stable order, validate funds and status, and commit both entries and balance changes together. M4 owns retention and replay of committed command outcomes by idempotency key. M5 integrates transactional outbox records for posted money events. Test concurrent commands, lost responses and rollback after a tentative write.

M2 requires a UUID operation reference and rejects a duplicate with 409. `TransactionService` uses exact `BigDecimal` values inside a transaction. `TransactionHistory` filters visible records by participating owned account and paginates by posted instant and UUID, without revealing another owner's account.

M4's `IdempotentPosting` wraps the financial workflow in a READ COMMITTED transaction that also reserves and completes its client key. See [transaction reliability](../m4-reliability.md).

M5 writes a versioned outbox event in the same transaction as the posting.
