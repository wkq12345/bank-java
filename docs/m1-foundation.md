# M1 Core Spring Boot Foundation

This guide records the M1 baseline. The current checkout uses the [M2 startup and verification instructions](m2-core-banking.md).

M0 architecture and milestone gates were approved on 4 December 2026. M1 delivers a Spring Boot service backed by PostgreSQL, a React service status page, and a verified starting point for the financial domain. The only migrated business setting is the simulated MYR currency.

## Project layout

```text
backend/
  pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/
  src/main/java/com/fincore/
    FinCoreApplication.java
    config/
    foundation/api/
    foundation/application/
    foundation/persistence/
  src/main/resources/
    application.yaml
    db/migration/V1__create_simulation_settings.sql
  src/test/java/com/fincore/
frontend/
  index.html, package.json, package-lock.json, tsconfig.json, vite.config.ts
  src/main.tsx
  src/app/
  src/features/status/
deploy/compose/compose.yaml
docs/
  modules/
```

## From request to database

1. Spring Security allows the documented GET routes and denies other requests. There is one filter chain. It uses stateless session handling in M1, retains CSRF protection, disables the default logout route and excludes the generated default user. Test-only validation controllers are absent from the packaged service.
2. Spring MVC routes `GET /api/v1/health` to the controller. Jackson serializes the immutable response record. Actuator's separate `/actuator/health` reports overall health without internal details.
3. The controller calls `FoundationStatusService`. Spring injects constructor dependencies and starts a read-only transaction on the service invocation. Spring Data creates a repository implementation at runtime. Hibernate maps the PostgreSQL row to an entity.
4. During startup Flyway applies V1 and records its checksum. Hibernate validates the mapped schema using `ddl-auto: validate`. Spring Data reads through that mapping, so a health test validates more than a hard-coded response.
5. `@RestControllerAdvice` turns validation failures and known database availability failures into HTTP problem details. Validation exposes field names and stable error codes. Server-side diagnostics correlate database availability problems without logging SQL or credentials. springdoc reads the MVC route and annotations to generate the OpenAPI document and serve Swagger UI.

## Java learning notes

| Concept | How to see it in M1 |
|---|---|
| OOP and encapsulation | The JPA entity hides its fields and exposes only the read operation the application needs. The controller, service and repository each have a different responsibility. |
| Interfaces and generics | `Repository<SimulationSettings, Short>` binds entity and ID types at compile time. Spring Data supplies the interface implementation. `Optional<SimulationSettings>` makes a missing row explicit. Return types such as `ResponseEntity<Object>` and `List<FieldIssue>` declare different boundaries. |
| Collections and streams | The exception handler maps Spring's collection of validation errors to typed field issues with a stream. `toList()` yields an unmodifiable result. |
| Records and enums | The health response and field issue are immutable data carriers. The enum makes the successful health state explicit. JPA uses a regular entity class because its identity and persistence lifecycle differ from a response DTO. |
| Exceptions and annotations | Trace a missing settings row from `orElseThrow` to the 503 handler. Compare `@RestController`, `@Service`, `@Transactional`, `@Entity` and the test-only `@Valid` input. Annotations connect a class or method to framework behavior. |
| Dependency injection and concurrency | Constructor injection makes collaborators explicit. Concurrent MVC requests share service instances, which hold final collaborators and no mutable request state. The transaction is scoped to the current invocation. Financial races and pessimistic locking are part of M2/M4. |
| Maven | The POM uses the Boot parent to align the dependency versions. The Wrapper pins Maven 3.10.2, the Enforcer requires Java 21, and scopes keep Testcontainers and test utilities out of the packaged service. Run `dependency:tree` to see the resolved graph. |

## Resolved stack

| Area | Versions |
|---|---|
| Toolchains | Temurin 21.0.13.1+2, Maven 3.10.2, Maven Wrapper 3.3.4, Node 24.23.0, npm 11.21.3 |
| Backend | Spring Boot 4.2.0, Spring MVC 7.1.0, Spring Security 7.2.0, Hibernate ORM 7.4.15.Final, Hibernate Validator 9.1.6.Final, springdoc 3.2.1 |
| Database | PostgreSQL 17.12, JDBC driver 42.7.14, Flyway 12.11.0 |
| Frontend | React and React DOM 19.3.1, Vite 8.4.1, Vite React plugin 6.3.1, TypeScript 6.0.3 |
| Automated tests | JUnit Jupiter 6.1.3, Mockito 5.24.0 via the Boot test starter, Testcontainers 2.0.5, Vitest 5.1.2 |

Maven Central resolved the candidate dependency tree before implementation. npm resolved the exact package versions with strict peer and engine checks under Node 24.23.0, and the installed graph reported zero known vulnerabilities in npm's audit. The installed Docker CLI was 29.9.3 and Compose was 5.7.0. Docker Desktop's Linux engine was unavailable on this workstation.

## Files added or updated

| Area | Files |
|---|---|
| Root and build | `README.md`, `AGENTS.md`, `.gitignore`, `.gitattributes`, `.node-version`, `backend/pom.xml`, Maven Wrapper scripts and properties, `frontend/package.json`, `frontend/package-lock.json`, `frontend/tsconfig.json`, `frontend/vite.config.ts` |
| Backend | Application class, web security configuration and API exception advice under `backend/src/main/java/com/fincore/`. Health response and controller, status service and exception, and settings entity and repository under `foundation/`. Application YAML and V1 migration under `backend/src/main/resources/`. |
| Frontend | `frontend/index.html`, `src/main.tsx`, `src/app/App.tsx`, `src/app/styles.css` and `src/features/status/api.ts` |
| Tests and local database | `FoundationTest.java`, `ApiExceptionHandlerTest.java`, `frontend/src/features/status/api.test.ts`, `deploy/compose/compose.yaml` |
| Documentation | Review index, architecture, database, API, security, verification, this guide and `docs/modules/foundation.md` |

## Start on Windows PowerShell

Use Java 21 and Node 24 on PATH, with `JAVA_HOME` pointing to Java 21. If using the downloaded project-local toolchains, run the following from `C:\Projects\fincore` in each shell that needs them.

```powershell
$env:JAVA_HOME = (Get-ChildItem .tooling/java -Directory | Select-Object -First 1).FullName
$fincoreNode = (Get-ChildItem .tooling/node -Directory | Select-Object -First 1).FullName
$env:Path = "$env:JAVA_HOME\bin;$fincoreNode;$env:Path"
java -version
node --version
```

Use a running Docker engine. Set a local password for the new Compose database and retain it securely for future starts using the same volume.

```powershell
$fincorePassword = Read-Host 'Local bank-java database password' -AsSecureString
$env:FINCORE_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $fincorePassword).Password
docker compose -f deploy/compose/compose.yaml up -d --wait
$env:FINCORE_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/fincore'
$env:FINCORE_DB_USER = 'fincore'
Set-Location backend
.\mvnw.cmd spring-boot:run
```

From a second shell at the project root, run React and open `http://127.0.0.1:5173`.

```powershell
Set-Location frontend
npm.cmd ci --strict-peer-deps --engine-strict
npm.cmd run dev
```

From another shell, verify the service responses. Swagger UI is available at `http://127.0.0.1:8081/swagger-ui.html`.

```powershell
Invoke-RestMethod http://127.0.0.1:8081/api/v1/health
Invoke-RestMethod http://127.0.0.1:8081/actuator/health
Invoke-RestMethod http://127.0.0.1:8081/v3/api-docs
curl.exe -s -o NUL -w '%{http_code}' http://127.0.0.1:8081/api/v1/accounts
```

Expect `UP`, `MYR`, and `simulated=true` from the application health endpoint. The account path returns `403`. For the local production build preview, run `npm.cmd run build` followed by `npm.cmd run preview` from `frontend` and open `http://127.0.0.1:4173`. Stop Vite and Spring with Ctrl+C. `docker compose -f deploy/compose/compose.yaml stop` stops the DB and preserves its volume.

## Reproduce automated checks

```powershell
# From backend, with running Docker for the PostgreSQL Testcontainers tests
.\mvnw.cmd -B -ntp verify
.\mvnw.cmd -B -ntp dependency:tree

# From frontend
npm.cmd ci --strict-peer-deps --engine-strict
npm.cmd test
npm.cmd run build
npm.cmd ls --depth=0
```

If Docker is unavailable, the same backend suite supports a freshly initialized disposable PostgreSQL cluster on loopback. Create a database and owner named `fincore_m1_test` on a dedicated non-default port such as 55433, then set the test variables below. The native path is confined to test sources and pins the host, database and user. Ordinary application datasource settings never select the test database.

```powershell
$env:FINCORE_TEST_POSTGRES_PORT = '55433'
$testPassword = Read-Host 'Disposable bank-java test database password' -AsSecureString
$env:FINCORE_TEST_POSTGRES_PASSWORD = [System.Net.NetworkCredential]::new('', $testPassword).Password
.\mvnw.cmd -B -ntp verify
```

### Run locally without Docker on this workstation

This workspace has an ignored, disposable PostgreSQL 17.12 cluster created for M1 verification. Use it only for this project. From the project root after setting up Java 21, start the cluster, set the application connection properties, and start the service.

```powershell
$localTools = (Resolve-Path .tooling).Path
& "$localTools\pgsql\bin\pg_ctl.exe" -D "$localTools\m1-db17" -l "$localTools\m1-db17.log" -o '-h 127.0.0.1 -p 55433' -w start
$env:FINCORE_DB_URL = 'jdbc:postgresql://127.0.0.1:55433/fincore_m1_test'
$env:FINCORE_DB_USER = 'fincore_m1_test'
$env:FINCORE_DB_PASSWORD = (Get-Content "$localTools\m1-db17.password" -Raw).Trim()
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Run React and verify the health endpoints as above. After stopping Spring, stop the cluster with `& "$localTools\pgsql\bin\pg_ctl.exe" -D "$localTools\m1-db17" -m fast -w stop`. You can also point the same datasource settings at another fresh bank-java-only PostgreSQL 17 database. Flyway applies the versioned migration at startup.

## Limits

Financial operations and their invariant tests are assigned to later gates. M1 uses an isolated local database owner for development. A separate migration identity and restricted runtime writer are needed with financial posting. Keycloak compatibility and the session and JWT flows enter at M3. No AWS resources were provisioned.

## M1 acceptance evidence

| Gate | Result |
|---|---|
| Boot with a fresh PostgreSQL database | Passed on native PostgreSQL 17.12 in an isolated loopback cluster. Flyway applied one migration and recorded V1 successfully. Hibernate initialized with schema validation enabled and the API read the inserted setting through JPA. |
| Automated backend tests and build | Maven Wrapper `verify` passed on Java 21.0.13.1. JUnit reported 5 passed, 0 failed, 0 errors and 0 skipped. The executable JAR excluded test controllers and Testcontainers. |
| Validation, OpenAPI and security | Tests confirmed field-level problem details, safe 503 handling, OpenAPI generation, Swagger UI and denied routes and methods. The packaged service served health and OpenAPI over loopback and returned 403 for the account route. Stopping the disposable database yielded a sanitized 503 problem response with a correlation ID. |
| React production build | Vitest reported 2 passed, 0 failed and 0 skipped. TypeScript checking and Vite production bundling passed. Vite preview forwarded health to the packaged backend. Headless Edge rendered the live Operational and MYR values. |
| Compose and Testcontainers | The Compose config validated and the PostgreSQL 17.12 Linux amd64 image manifest exists. Docker Desktop did not expose a working Linux engine, so the Compose startup and Testcontainers runtime path remain unverified here. |

The approved M1 application acceptance criteria were met on the native database path. Manual review and approval are pending before M2.
