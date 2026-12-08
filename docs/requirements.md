# Requirements specification

bank-java is a digital banking simulation focused on Java, database transactions, double-entry accounting, concurrency, authorization and failure recovery. TechOps covers computer retail, repair and inventory workflows. bank-java owns its own database, credentials, infrastructure and demo data. All balances, accounts, merchants and payment instructions are synthetic. External payment gateways, real banking accounts, card data, foreign exchange, interest, lending and legal compliance certification are outside the initial scope.

| ID | Actor | Required behavior |
|---|---|---|
| FC-01 | Visitor, customer | Register, sign in and out, view or edit own permitted profile and settings. |
| FC-02 | Customer | View dashboard, open and manage owned accounts, and view balance and account status. |
| FC-03 | Customer | Deposit and withdraw simulated funds, and transfer to another simulated account by public transfer reference. |
| FC-04 | Customer | Pay synthetic merchants and view payment status and reference. |
| FC-05 | Customer | Filter transaction history, download dated statements, and view and mark in-app notifications. |
| FC-06 | Customer, operator | Customer can freeze own account. Operator can freeze or unfreeze with a reason. An account frozen for review rejects customer postings in either direction. |
| FC-07 | Read-only administrator, operator | View customers, accounts and transactions. Authorized operators may manage customer and account status with an audit reason. |
| FC-08 | Risk reviewer | Review simulated rule hits, record dispositions and reasons, and view case history. Initial rules flag for review. |
| FC-09 | Payments operator | Reverse an eligible payment in full once, documenting the reason and linking the compensating posting. |
| FC-10 | Reconciliation operator, auditor | Run and review scheduled or manually initiated reconciliation and investigate discrepancies. |
| FC-11 | Auditor, operations user | View authorized audit reports and system health. |
| FC-12 | System | Guarantee balanced and immutable journals, atomic posting, access isolation, duplicate prevention and recoverable asynchronous delivery. |

## Proposed business rules

- Start with one simulated currency, using MYR formatting, and no overdraft, fees, pending holds or partial reversals. State the simulated nature of balances in the interface. New accounts start at zero.
- Account lifecycle is `ACTIVE ↔ FROZEN` or `ACTIVE → CLOSED`. Closure requires zero balance, no pending payment and operator authorization. Closed accounts retain history. Reversals that require a frozen or closed account stay unresolved for authorized review. A deactivated customer loses access without changing financial records.
- Virtual deposits and withdrawals use a simulator clearing ledger. Apply configurable transaction limits and rate limits to control demo abuse. Validate status, amount, currency and authorization before posting. Reject self-transfers and inactive recipients. Resolve destinations without exposing customer profiles.
- History and statements include posted entries, including reversals, with stable ordering and UTC timestamps. History supports account, date, status and type filters where applicable. Use posted-only balances for statements and an exclusive upper date bound. Propose CSV first with spreadsheet-safe escaping.
- Risk reviewers can mark cases reviewed, dismiss or escalate them. A flag creates a review case. Account freezing remains a separately authorized action.

## User interface

The customer portal includes Dashboard, Accounts, Transfers, Payments, Transactions, Statements, Notifications and Settings. The administration portal includes Overview, Customers, Accounts, Transactions, Risk Monitoring, Reconciliation, Audit Logs and System Monitoring.

Use responsive layouts, keyboard-accessible forms and tables, visible focus, labelled controls, status text alongside color, light and dark themes, and loading, empty, error and retry states. Show amount and destination for confirmation and give the user a stable submission reference for pending or completed operations.
