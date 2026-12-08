# Foundation

M1 owns bootstrapping and the public, read-only status contract. `HealthController` maps the application result to a record. `FoundationStatusService` reads the seeded currency in a read-only Spring transaction. `SimulationSettingsRepository` exposes one lookup and Spring Data generates the implementation. Its JPA entity uses a protected constructor and field access. The Flyway migration owns database DDL and Hibernate validates the mapping.

The React status page reads the contract via the same-origin Vite proxy in development and preview. It handles loading, unavailable responses and retry. The health endpoint makes no financial writes. Startup, security, OpenAPI and schema are exercised by the [M1 verification commands](../m1-foundation.md).
