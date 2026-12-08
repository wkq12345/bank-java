# Draft REST contract

Use `/api/v1` for JSON application endpoints. M1 implements `GET /api/v1/health`, returning `{"status":"UP","currency":"MYR","simulated":true}` when simulation settings are readable and a `503` problem response when they are unavailable. The OpenAPI document is at `/v3/api-docs` and Swagger UI at `/swagger-ui.html`. The following planned business endpoints are relative to `/api/v1`.

| Method and route | Request and result | Access and milestone |
|---|---|---|
| GET `/me` and PATCH `/me/profile` | Identity summary or permitted profile changes | Signed-in user, M3 |
| GET, POST `/accounts` and GET `/accounts/{id}` | List or create owned accounts, or retrieve current status and balance | Owner, M2 locally and M3 authenticated |
| POST `/accounts/{id}/freeze` | Freeze own account and return status | Owner, M3 |
| POST `/accounts/{id}/deposits`, `/accounts/{id}/withdrawals` | Amount and currency. Return posted transaction. | Owner, M2 locally and M3 authenticated |
| POST `/transfers` | Source account ID, destination reference, amount and currency. Return posted transaction. | Source owner, M2 locally and M3 authenticated |
| GET `/transactions`, `/transactions/{id}` | Cursor, account, date, type and optional status filter. Return visible records and masked counterparty detail. | Owner of a participating account, M2 locally and M3 authenticated |
| GET `/merchants` | Active synthetic merchant references and names | Customer, M6 |
| POST `/payments`, GET `/payments/{id}` | Source account ID, merchant ID, amount and currency. Create or retrieve payment. | Owner, M6 |
| GET `/accounts/{id}/statements?from=&to=` | Download a dated CSV with opening and closing totals and posted entries | Owner, M6 |
| GET `/notifications`, PUT `/notifications/{id}/read` | Paged inbox and idempotent mark-read state | Recipient, M5 |
| GET `/admin/customers`, `/admin/accounts`, `/admin/transactions` | Paged queries with scoped detail | Assigned reader, M6 |
| PATCH `/admin/customers/{id}/status`, `/admin/accounts/{id}/status` | Target status and reason. Check legal transition under lock. | Authorized operator, M6 |
| GET `/admin/risk-cases`, PATCH `/admin/risk-cases/{id}` | List cases and record disposition and reason | Risk reviewer, M6 |
| POST `/admin/payments/{id}/reversals` | Reason. Return compensating transaction reference. | Payments operator, M6 |
| POST, GET `/admin/reconciliation-runs`, GET `/admin/reconciliation-runs/{id}` | Start a run, list runs or retrieve findings | Reconciliation operator or authorized reader, M6 |
| GET `/admin/audit-events`, GET `/admin/health` | Filtered audit data or redacted operational summary | Auditor or operations user as applicable, M6 |

Registration, login and logout run through the OIDC provider and server-side browser session at M3. Provisioning is idempotent against issuer and subject. M2 financial and customer routes require a Spring-authenticated UUID principal, supplied only by tests until M3 adds authentication.

## Implemented M2 contract

- `GET /customers/me` reads the caller's simulated profile. `PUT /customers/me` creates or updates its `displayName` and returns the profile. Accounts can then be created at zero, listed, or read individually.
- Deposits, withdrawals and transfers require a fresh UUID `operationReference`. It becomes the immutable transaction ID. A duplicate returns `409 DUPLICATE_REFERENCE`. M4 adds request replay via an idempotency key.
- Deposit and withdrawal bodies include `operationReference`, decimal string `amount` and `currency`. Transfers also require `sourceAccountId` and `destinationReference`. Money commands return `201` and the transaction URL.
- Transaction history supports `account`, `type`, `from` inclusive, `to` exclusive, `limit` and `cursor`. Use an offset-aware ISO timestamp. The response has `items` and `nextCursor`. M2 records committed postings only. Both owners can find a transfer without disclosing counterparty details.
- Reconciliation runs through the Java application service and its integration tests. Operator endpoints and scheduled reconciliation arrive at M6.

## M4 additions

Money commands require an `Idempotency-Key`. An identical retry uses the original operation reference and returns the original committed response. Account read responses include `label` and `version`. The owner can update the label via `PATCH /accounts/{id}` with the current version. See [transaction reliability](m4-reliability.md).

## Representations and errors

- Send amounts and balances as JSON strings such as `"25.00"`, currency as `"MYR"`, IDs as UUID strings and timestamps as ISO 8601 UTC. Clients format for display and send the original decimal strings for commands.
- A posted transaction includes `id`, `type`, `amount`, `currency`, `postedAt` and `status`. A payment includes `id`, `merchantId`, `sourceAccountId`, `status` and a transaction reference where posted. A posted payment returns `201` and a `Location` header. A terminal payment rejection returns a problem code and a payment reference when persisted. Reconciliation start returns `202` and a run location.
- From M4 require `Idempotency-Key` for money commands. Replay the recorded status and stable safe response for an identical authorized request, even if the underlying payment later changes state. Return `409` for a key/payload mismatch or an in-flight request that exceeds the server wait budget. Keep authorization checks on replay. Where outcome is uncertain, the client retries with the same key. Keys and raw tokens stay out of logs.
- Return `application/problem+json` with a stable code, correlation ID and optional field validation errors. Use `400` for invalid input, `401` for missing or expired credentials, `403` for missing role, `404` for nonexistent or inaccessible customer-owned resources, `409` for illegal state or idempotency conflict, `422` for insufficient funds, `429` with retry guidance for rate limits, and `503` for temporary unavailability. Avoid exposing stack traces, private identifiers or account existence through errors. [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html)
- Paginate with opaque cursors bound to filters and a stable order. Propose 25 default and 100 maximum. Validate date ranges and statement size.
