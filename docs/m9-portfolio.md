# bank-java Portfolio Evidence

bank-java is a simulated MYR banking and payment system built with Java, Spring Boot, PostgreSQL, Kafka, Keycloak and React. The demo models accounting, authorization and failure recovery with synthetic users, merchants and funds.

## Architecture

```mermaid
flowchart LR
    Browser --> Caddy
    Caddy --> Spring[Spring Boot modular monolith]
    Caddy --> Keycloak
    Spring --> Postgres[(PostgreSQL ledger and outbox)]
    Postgres --> Relay[Outbox relay]
    Relay --> Kafka
    Kafka --> Inbox[Notification consumer]
    Kafka --> Risk[Risk consumer]
    Inbox --> Postgres
    Risk --> Postgres
    Prometheus --> Spring
    Grafana --> Prometheus
```

- [Architecture and decisions](architecture.md)
- [Database ERD and invariants](database.md)
- [REST contract](api.md)
- [OIDC and authorization](m3-security.md)
- [Local deployment and operations](m8-deployment.md)
- [Milestone acceptance criteria and test matrix](verification.md)

## Evidence-backed project highlights

- Implemented a double-entry posting boundary that writes balances, journals, audit events, idempotency outcomes and outbox rows in one PostgreSQL transaction.
- Verified concurrent withdrawals, duplicate request handling, reversal compensation and reconciliation with PostgreSQL integration tests.
- Demonstrated durable delivery with Kafka 4.4 after a broker outage, including inbox deduplication and routing an unsupported event to a dead-letter topic.
- Verified browser registration and PKCE, API audience checks, CSRF enforcement and rejection of an ID token on the bearer API.
- Ran a 15-minute local Docker benchmark at 20 banking requests per second. All 18,000 banking requests and 75 OAuth token refreshes completed without HTTP errors or dropped iterations.
- Restored 6,665 journaled transactions from a post-load PostgreSQL backup. All restored balances matched the source, and all journals balanced.
- Validated a mocked Terraform plan for a private EC2 demo host with encrypted storage and no public IP.

## Execution boundaries

The local stack demonstrates the implementation and recovery mechanisms. Hosted GitHub Actions execution and the AWS account-specific deployment are pending. The sustained run used a single account on the local dataset. Hosting recovery targets and larger-dataset performance remain unverified. The [M8 deployment report](m8-deployment.md) records the initial stress-test miss and its rerun.

For a walkthrough, start on the Compose frontend. Register a synthetic user, create an account, deposit MYR, make a demo merchant payment, export a statement and mark a notification read. Use Grafana for service telemetry. Reproduce broker outage and post-start recovery with the M5 verification instructions and use the M8 restore script to demonstrate accounting continuity after recovery. [Local release](m8-deployment.md) · [Event delivery verification](m5-event-delivery.md)
