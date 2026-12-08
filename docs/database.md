# Database design and ERD

The logical ERD spans M2 through M6. Introduce tables through milestone-specific Flyway migrations. Use UUID primary keys and `timestamptz` for instants. PK, FK and UK denote primary, foreign and unique keys. PostgreSQL is the source of truth.

V1 establishes the simulator currency and its JPA mapping. V2 creates customers, bank accounts, ledger accounts, transactions, journals and entries. The M2 currencies are implicit MYR across the schema. Runtime role `bank_java_app` can read financial tables and invoke the sanctioned posting functions. Flyway uses the separate owner. See the [implemented M2 model](m2-core-banking.md) for deviations from the long-range ERD.

```mermaid
erDiagram
    IDENTITY_LINK ||--o| CUSTOMER : identifies
    CUSTOMER ||--o{ BANK_ACCOUNT : owns
    BANK_ACCOUNT o|--|| LEDGER_ACCOUNT : projects
    LEDGER_ACCOUNT ||--o{ LEDGER_ENTRY : receives
    BANK_TRANSACTION ||--|| LEDGER_JOURNAL : posts
    LEDGER_JOURNAL ||--|{ LEDGER_ENTRY : contains
    MERCHANT ||--o{ PAYMENT : accepts
    LEDGER_ACCOUNT ||--o| MERCHANT : settles
    BANK_ACCOUNT ||--o{ PAYMENT : funds
    PAYMENT o|--o{ BANK_TRANSACTION : produces
    BANK_TRANSACTION o|--o| BANK_TRANSACTION : reverses
    CUSTOMER ||--o{ NOTIFICATION : receives
    BANK_TRANSACTION ||--o{ RISK_CASE : triggers
    RECONCILIATION_RUN ||--o{ RECONCILIATION_FINDING : records
    BANK_ACCOUNT o|--o{ RECONCILIATION_FINDING : concerns
    IDENTITY_LINK {
        uuid id PK
        text issuer
        text subject
        text status
    }
    CUSTOMER {
        uuid id PK
        uuid identity_id FK,UK
        text display_name
        text status
        bigint version
    }
    BANK_ACCOUNT {
        uuid id PK
        uuid customer_id FK
        uuid ledger_account_id FK,UK
        text transfer_reference UK
        text currency
        text status
        numeric balance
        bigint version
    }
    LEDGER_ACCOUNT {
        uuid id PK
        text code UK
        text currency
        text normal_side
    }
    BANK_TRANSACTION {
        uuid id PK
        uuid payment_id FK
        uuid reversal_of_id FK,UK
        text type
        numeric amount
        text currency
        timestamptz posted_at
    }
    LEDGER_JOURNAL {
        uuid id PK
        uuid transaction_id FK,UK
        text currency
        timestamptz posted_at
    }
    LEDGER_ENTRY {
        uuid id PK
        uuid journal_id FK
        uuid ledger_account_id FK
        text side
        numeric amount
    }
    MERCHANT {
        uuid id PK
        uuid ledger_account_id FK,UK
        text display_name
        text status
    }
    PAYMENT {
        uuid id PK
        uuid merchant_id FK
        uuid source_account_id FK
        numeric amount
        text currency
        text status
        bigint version
    }
    NOTIFICATION {
        uuid id PK
        uuid customer_id FK
        uuid event_id
        timestamptz read_at
    }
    RISK_CASE {
        uuid id PK
        uuid transaction_id FK
        text rule_code
        text rule_version
        text status
    }
    RECONCILIATION_RUN {
        uuid id PK
        timestamptz started_at
        text status
    }
    RECONCILIATION_FINDING {
        uuid id PK
        uuid run_id FK
        uuid account_id FK
        numeric projected_balance
        numeric ledger_balance
        text finding_type
    }
    IDEMPOTENCY_RECORD {
        uuid id PK
        text principal_id
        text operation
        text client_key
        text request_fingerprint
        integer response_status
        uuid result_id
        jsonb response_body
    }
    OUTBOX_EVENT {
        uuid event_id PK
        uuid aggregate_id
        text event_type
        integer schema_version
        uuid correlation_id
        jsonb payload
        integer attempts
        timestamptz next_attempt_at
        uuid claim_token
        timestamptz claim_expires_at
        timestamptz published_at
    }
    CONSUMER_RECEIPT {
        text consumer_name PK
        uuid event_id PK
        timestamptz processed_at
    }
    AUDIT_EVENT {
        uuid id PK
        uuid actor_identity_id
        text action
        text target_type
        uuid target_id
        uuid correlation_id
        timestamptz occurred_at
    }
```

Nullable references include `BANK_TRANSACTION.payment_id`, `BANK_TRANSACTION.reversal_of_id`, and `RECONCILIATION_FINDING.account_id` for run-wide findings. Outbox, receipt and audit use immutable logical references, supporting stable delivery and history independently of the source object lifecycle.

## Accounting and constraints

- Use Java `BigDecimal` created from decimal strings. Define `numeric(19,2)` for posted amounts and balances, positive movement amounts and a nonnegative customer balance check. Canonicalize to two decimals with `RoundingMode.UNNECESSARY` and reject fractional cents and range overflow before persistence. Use exact addition and subtraction. If a future calculation needs rounding, document a distinct business rule before introducing it.
- Treat customer balances and merchant payable as credit-normal liabilities. A virtual deposit debits simulator clearing and credits the customer account. Withdrawal debits the customer account and credits clearing. Transfer debits the source and credits the destination. Merchant payment debits the customer and credits merchant payable. Reversal writes the full opposite entries and records the original transaction ID. Keep simulator control accounts entry-based so ordinary postings need no shared balance lock.
- Enforce at least two entries, equal total debits and credits, uniform currency and one journal per committed transaction at the persistence boundary. A row CHECK cannot validate aggregates. Propose a single database posting routine with exclusive insert access to journal tables and domain validation before the call. The routine inserts the complete journal in the parent transaction, and the runtime role has no direct journal update or delete privileges. Verify committed transactions have exactly one journal with a deferred constraint or equivalent atomic persistence enforcement.
- Enforce unique issuer/subject, ledger links, original reversal references, payment posting type per payment, transaction/rule code/rule version, event/recipient and consumer/event receipt. Scope idempotency uniqueness to principal, operation and key. A canonical semantic request fingerprint includes amounts and resource references. Same-key requests with different fingerprints fail. Commit successful outcomes and selected terminal business rejections under an explicit policy. Keep the minimum safe response fields needed for stable replay. Database failures roll back the reservation and posting together. Retain committed money-command keys for the lifetime of demo transaction records so late retries cannot silently post again.
- Start with indexes on owner/account lookup, ledger entries by account and journal, history sort keys, payment status, unpublished outbox work and audit target/time. Use posted time plus immutable ID for history cursors. Use restricted runtime credentials and a separate migration owner. Retain historic references and avoid cascading deletes of financial records.
- Reconciliation uses one PostgreSQL repeatable-read snapshot for balance and ledger reads. Calculate credit minus debit for customer accounts, validate journal totals and reversal relationships, and record discrepancies for review. A correction requires a documented accounting operation. A snapshot-based scan has a transaction-duration cost. Measure it before changing to a multi-batch design with an explicit consistent cutoff.
