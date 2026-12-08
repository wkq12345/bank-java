# bank-java

bank-java is a Java banking simulation with MYR accounts, double-entry journals, merchant payments, reversals, statements, event-driven notifications and reconciliation. The banking and ledger modules run in one Spring Boot deployable.

For a browser demonstration, start with the [Docker release guide](docs/m8-deployment.md). The [portfolio evidence](docs/m9-portfolio.md) summarizes the architecture and verified results.

For daily work, see [Local development](docs/local-development.md). Start the infrastructure with `docker compose up -d`, then run the backend and frontend in their own terminals.

- [Run and verify M2](docs/m2-core-banking.md)
- [Enable Keycloak and verify M3 security](docs/m3-security.md)
- [Verify M4 transaction reliability](docs/m4-reliability.md)
- [Run and verify M5 event delivery](docs/m5-event-delivery.md)
- [Use the M6 customer and administration flows](docs/m6-advanced-banking.md)
- [Read the M7 deployment boundary decision](docs/m7-deployment-boundary.md)
- [Run the M8 Docker release and monitor bank-java](docs/m8-deployment.md)
- [Read the M9 portfolio and verification evidence](docs/m9-portfolio.md)
- [Run and verify M1](docs/m1-foundation.md)
- [Architecture, requirements and module documentation](docs/README.md)
