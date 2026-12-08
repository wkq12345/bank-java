# bank-java M0 review

See the [M8 deployment guide](m8-deployment.md) for the local Docker release, operations and the AWS approval boundary.

| Document | Review scope |
|---|---|
| [Requirements](requirements.md) | Scope, users, business rules and frontend requirements |
| [Architecture](architecture.md) | Boundaries, folder structure, database transaction flow, events and architecture decisions |
| [Database design](database.md) | ERD, table constraints and accounting model |
| [API contract](api.md) | Routes, payload rules, errors and authorization |
| [Security](security.md) | Identity options, access controls, privacy and rate limiting |
| [Technology and infrastructure](technology.md) | Compatibility evidence, workstation checks and sizing |
| [Milestones and verification](verification.md) | Dependencies, acceptance gates, test matrix and approvals |
| [Project conventions](../AGENTS.md) | Development and milestone rules |
| [Foundation](modules/foundation.md) | Spring Boot, health API, validation and React status |

## Modules

- [Identity](modules/identity.md)
- [Customer](modules/customer.md)
- [Account](modules/account.md)
- [Transaction](modules/transaction.md)
- [Ledger](modules/ledger.md)
- [Payment](modules/payment.md)
- [Notification](modules/notification.md)
- [Risk](modules/risk.md)
- [Reconciliation](modules/reconciliation.md)
- [Audit](modules/audit.md)
- [Statement](modules/statement.md)
- [Administration](modules/admin.md)
- [Customer and administration portals](modules/portals.md)
- [Monitoring](modules/monitoring.md)
