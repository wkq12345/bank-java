# Payment

M4 owns the lifecycle and transition tests. M6 adds synthetic merchants and operator reversals. Resolve `PENDING → POSTED` or `PENDING → REJECTED` within the synchronous creation command. Use `POSTED → REVERSED` for a committed full reversal. A transient database failure rolls back creation and allows retry with the same key. Commit posting or reversal and the corresponding state together using the Transaction interface. A failed reversal preserves `POSTED`, records the attempt under the audit policy, and allows authorized follow-up. Test duplicate payments, illegal transitions and recovery across failure and restart.

`PaymentStatus` defines and tests this transition policy in M4. Merchant workflows and persistence arrive in M6.

M6 seeds two simulated merchants. Their payables appear in the journal, while the customer's account projection changes through the shared posting writer. Reversals require a payment operator, unique reference and reason. The result can be replayed with the same key and content.

Migration V8 updates the two seeded merchants' display names to bank-java Books and bank-java Cafe. Their IDs, ledger accounts and posted transactions are retained.
