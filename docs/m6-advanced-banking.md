# M6 Advanced Banking

M6 adds simulated merchant payments, full compensating reversals, downloadable CSV statements, deterministic risk review, Spring Batch reconciliation, and a role-scoped customer and administration portal.

## Posting and reversal

Payment requests carry a client key and operation UUID. Java checks ownership, funds, account status, merchant eligibility and the lifecycle transition. PostgreSQL uses the same journal writer used by deposits and transfers. A payment debits the source account and credits a demo merchant payable. A full reversal swaps those entries and links to the original posting. A unique reversal reference, a locked payment row, and one transaction protect against a second reversal or a partial commit.

Statements use UTC dates with an exclusive end date. A repeatable-read snapshot gives the starting and closing balances and signed ledger entries one consistent view. The CSV contains typed values from the ledger and omits free-text fields.

## Operations

- Risk review consumes posted-event notifications in its own Kafka consumer group. The simulated MYR 1,000 threshold creates one case per operation and rule version. Reviewers must supply a reason. The rule flags activity for review without freezing the account.
- Reconciliation uses a Spring Batch tasklet. The job executes its checks in one repeatable-read transaction and saves the report and audit entry. Use a reconciliation operator for interactive runs. Set `BANK_JAVA_RECONCILIATION_CRON` to a six-field UTC cron expression to enable scheduling.
- Administration requires the corresponding Keycloak role. Support staff can review records and authorized operators can change account or customer status. Other roles can manage payment reversals, risk cases, reconciliation, audit history or event monitoring. The administrative lists display up to 100 records per view.

## Run locally

See [Local development](local-development.md) for the current Compose, Maven and React commands.

Maven verification covers merchant replay, compensating reversals, statements, persisted reconciliation and audited risk review.
