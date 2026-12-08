# Local development

Use Docker Desktop in Linux container mode, Java 27 and Node 24. The project-root .env file holds local credentials for Compose and Spring. Keep the file out of Git.

| Service | Development address |
| --- | --- |
| React | http://127.0.0.1:5173 |
| Spring Boot | http://127.0.0.1:8081 |
| PostgreSQL | 127.0.0.1:55432, database bank_java |
| Keycloak | http://127.0.0.1:15173/auth, realm bank-java |
| Kafka | 127.0.0.1:19092 |

## Daily startup

From the repository root, start infrastructure with:

```powershell
docker compose up -d
```

On a cold start, use `docker compose ps` to check that all three services are healthy before launching Spring Boot. Keycloak discovery runs during backend startup.

In a separate PowerShell terminal, open the backend directory and run:

```powershell
.\mvnw.cmd spring-boot:run
```

The Maven run goal activates the local Spring profile. DevTools restarts Spring when your IDE recompiles changed classes. Stop or restart the backend with Ctrl+C in its terminal.

In another terminal, open the frontend directory. Run npm ci on a new checkout, then run:

```powershell
npm run dev
```

Open http://127.0.0.1:5173. Use that exact origin for sign-in. Stop Vite with Ctrl+C, and stop the infrastructure with docker compose stop from the root. If a port is occupied, identify the process with Get-NetTCPConnection and Get-Process before deciding how to free it. Vite reports an occupied port immediately.

## First setup and preserved data

Existing installations use migrated external volumes. Compose requires the named volumes to exist before startup. For a genuinely fresh installation, copy .env.example to .env, fill each password and secret with a strong locally generated value, and explicitly create the empty volumes once:

```powershell
'postgres', 'keycloak', 'kafka', 'grafana', 'prometheus' | ForEach-Object {
    docker volume create "bank-java-${_}-data"
}
```

The copied deployment volumes preserve the previous Docker installation. The PostgreSQL database and owner were renamed on a copy. Flyway V9 renames the restricted app role in place, then updates seeded merchant display names. Fresh instances initially create the role named in V2–V7 so those migrations can run with their original checksums. V10 updates verified local issuer links while keeping identity UUIDs and Keycloak subjects. A checkout with a different issuer requires verifying its Keycloak subjects before migrating any identity links.

The previous Docker volumes, native PostgreSQL directory and backups remain available for recovery. The old Kafka groups had zero lag at cutover, and the database had no unpublished outbox rows. Historical topics and offsets remain on the copied broker. Current publishing and consumer groups use the bank-java names.

When repeating the cutover, stop all writers before copying volumes. Compare every existing identity subject against the source Keycloak users, then rename the realm and client on the copy. Keep the protocol mappers for roles and API audience, updating their claim and audience names together with Spring Security. Verify that user IDs and database identity UUIDs are unchanged before using the new realm. For rollback, stop the new stack and use the old volumes with the pre-migration checkout. After new writes have landed, reconcile those writes before switching back to the old copies.

Use the [packaged deployment guide](m8-deployment.md) for the full-container layout. Stop the daily infrastructure first because the layouts share data volumes.

## Verification

Use .\mvnw.cmd verify from backend with Docker available. The suite creates a disposable PostgreSQL database. To include asynchronous delivery and dead-letter integration coverage, set BANK_JAVA_TEST_KAFKA=true and set BANK_JAVA_KAFKA_BOOTSTRAP to a dedicated disposable broker. Run npm run build and npm test from frontend.
