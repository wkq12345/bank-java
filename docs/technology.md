# Technology compatibility and infrastructure

## Candidate baseline reviewed 4 December 2026

The table records compatibility from publisher documentation. Keep exact versions in the Maven parent, Maven Wrapper and npm lockfile when M1 starts. Choose available stable patches and check security advisories again before installing dependencies.

| Layer | Proposed versions and compatibility evidence |
|---|---|
| Runtime and build | Java 21 with Maven Wrapper targeting Maven 3.10.2. Spring Boot 4.2.0 supports Java 21 and requires Maven 3.6.3 or newer. Enforce the toolchain in local builds and CI. [Spring Boot system requirements](https://docs.spring.io/spring-boot/4.2/system-requirements.html), [Maven installation](https://maven.apache.org/install.cgi) |
| Spring libraries and tests | Use the Boot 4.2.0 parent/BOM for MVC, JPA/Hibernate, validation, Spring Security, Spring Batch when added, Actuator/Micrometer, JUnit, Mockito and Testcontainers. The documented BOM includes Hibernate ORM 7.4.15.Final and Testcontainers 2.0.5. [Managed coordinates](https://docs.spring.io/spring-boot/4.2/appendix/dependency-versions/coordinates.html), [Docker runtime requirements](https://java.testcontainers.org/supported_docker_environment/) |
| SQL and migrations | PostgreSQL 17 with the same patched server line in developer, test and deployed environments. Boot manages PostgreSQL JDBC 42.7.14 and Flyway 12.11.0, including the explicit PostgreSQL database module. PostgreSQL 17 is a supported server and listed by Flyway. [PostgreSQL support policy](https://www.postgresql.org/support/versioning/), [Flyway database support](https://documentation.red-gate.com/flyway/getting-started-with-flyway/system-requirements/supported-databases-and-versions), [Boot BOM](https://docs.spring.io/spring-boot/4.2/appendix/dependency-versions/coordinates.html) |
| HTTP documentation | springdoc-openapi WebMVC UI 3.2.1 explicitly pairs with Spring Boot 4.2.x. Exercise the generated OpenAPI endpoint with the real MVC build. [springdoc compatibility matrix](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot) |
| Browser toolchain | Node 24 LTS, npm, React and React DOM 19 at matching patch levels, Vite 8 with React plugin 6, TypeScript 6 as the initial compiler candidate. Vite documents the Node range and React plugin pairing. Verify the exact stable template peer dependencies, React types, and TypeScript type-check and production build together in M1. [Node release lines](https://nodejs.org/en/about/previous-releases), [React versions](https://react.dev/versions), [Vite 8 release](https://vite.dev/blog/announcing-vite8), [TypeScript 6 release](https://devblogs.microsoft.com/typescript/announcing-typescript-6-0/) |
| Browser testing | Vitest 5 candidate with Node 24 and Vite 8. Playwright on Node 24. Verify resolved Vitest peer dependencies and pin Playwright with its matching downloaded browsers on Linux CI. [Vitest 5 requirements](https://vitest.dev/guide/migration/), [Playwright requirements](https://playwright.dev/docs/intro) |
| Messaging from M5 | Boot 4.2.0 manages Kafka client 4.4.0. Pair with a patched Kafka 4.4 KRaft candidate and confirm broker availability plus container compatibility at M5. Kafka 4.4 documents Java 21 support. [Boot BOM](https://docs.spring.io/spring-boot/4.2/appendix/dependency-versions/coordinates.html), [Kafka Java versions](https://kafka.apache.org/44/operations/java-version/), [Kafka upgrades](https://kafka.apache.org/44/getting-started/upgrade/) |
| Operational tooling | Docker Compose profiles for optional services and GitHub Actions for CI. Defer exact Redis, Prometheus, Grafana, k6 and Terraform/provider version pins to the milestone that enables them. Recheck the runtime, image platform and required exporter or provider interfaces at that point. |

The workstation reported Java 23 on PATH and Maven 3.10.2 using Java 23. Docker Compose v5.7.0 is installed. Node and npm were absent from the no-profile shell PATH. M1 needs an accessible Java 21 toolchain and Node 24, plus verification of Docker engine access, Maven dependency resolution, PostgreSQL migration, generated OpenAPI, npm peer resolution and production build. M0 made no installations. Compatibility across the running stack remains to be tested.

## Initial resource estimates

Assume a low-traffic synthetic portfolio demo, one application replica initially, about 100,000 posted transactions for the first benchmark dataset and bounded event/log retention. Values are capacity estimates for planning.

| Environment | Starting resources | Included services |
|---|---|---|
| M1–M2 development | 4 logical cores, 8 GB host RAM, 20 GB free disk | Java and Node, PostgreSQL container, on-demand Testcontainers |
| M5–M8 full local profile | 8 logical cores, 16 GB host RAM, 40–60 GB free disk | App, PostgreSQL, OIDC provider, single KRaft broker, optional Redis and monitoring |
| CI job | 2–4 vCPU, 7–8 GB RAM, 20 GB free disk | Split frontend, JVM integration and browser jobs as needed. Isolated PostgreSQL/Kafka, pinned Playwright browsers. Run load tests separately. |
| AWS portfolio demo, M8 | One app container at 1–2 vCPU and 1–2 GiB RAM. Private PostgreSQL at about 2 vCPU, 2–4 GiB RAM and 20–50 GiB initial storage. Budget separately for the IdP, Kafka, reverse proxy and metrics. | One regional environment, HTTPS, private data services, registry, encrypted backups and scoped deployment identity. Confirm region availability and monthly spend before provisioning. |

For hosted Kafka, compare a small demo broker against a managed broker using the actual region, uptime requirements and budget. A single broker shows recovery after restart and provides no high-availability guarantee. Estimate Kafka disk using event bytes × event rate × retention × replication, plus overhead. Also account for PostgreSQL indexes, WAL and retained backups, monitoring retention, registry and network egress. Track CPU, pool wait, lock wait, heap, disk, lag and outbox age before resizing. Provide initial infrastructure through Terraform only at M8, with separate state and a disposable restore environment. Use structured logs, metrics, bounded retention and alerts. [Prometheus storage planning](https://prometheus.io/docs/prometheus/latest/storage/)

## Scope and risk tradeoffs

- Defer Redis until a shared limiter/session or measured cache bottleneck justifies it. Ledger balances, authorization and idempotency depend on database truth. Caching those decisions adds correctness risk.
- Use Kafka for durable asynchronous learning at M5. Skip a schema registry, CDC platform and Kafka Streams initially. Version JSON event contracts and verify compatibility in CI. A polling relay exercises transactional delivery without extra infrastructure.
- Use Spring Batch at M6 for scheduled reconciliation and job tracking. Validate how the job maintains a consistent snapshot before introducing chunking or parallelism.
- Kubernetes, service mesh, AI-assisted risk scoring and a custom OAuth provider add complexity without supporting the first milestones. Use testable deterministic risk rules and a standard identity provider.
- Reserve M7 for a measured extraction decision. Independent services add failure modes, operational burden and data migration work. Keep ledger and posting inside one transactional boundary. M8 can deploy the monolith if M7 finds no extraction case.
