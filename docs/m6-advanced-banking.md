# M6 Advanced Banking

M6 adds simulated merchant payments, full compensating reversals, downloadable CSV statements, deterministic risk review, Spring Batch reconciliation, and a role-scoped customer and administration portal.

## Posting and reversal

Payment requests carry a client key and operation UUID. Java checks ownership, funds, account status, merchant eligibility and the lifecycle transition. PostgreSQL uses the same journal writer used by deposits and transfers. A payment debits the source account and credits a demo merchant payable. A full reversal swaps those entries and links to the original posting. A unique reversal reference, a locked payment row, and one transaction protect against a second reversal or a partial commit.

Statements use UTC dates with an exclusive end date. A repeatable-read snapshot gives the starting and closing balances and signed ledger entries one consistent view. The CSV contains typed values from the ledger and omits free-text fields.

## Operations

- Risk review consumes posted-event notifications in its own Kafka consumer group. The simulated MYR 1,000 threshold creates one case per operation and rule version. Reviewers must supply a reason. The rule flags activity for review without freezing the account.
- Reconciliation uses a Spring Batch tasklet. The job executes its checks in one repeatable-read transaction and saves the report and audit entry. Use a reconciliation operator for interactive runs. Set `FINCORE_RECONCILIATION_CRON` to a six-field UTC cron expression to enable scheduling.
- Administration requires the corresponding Keycloak role. Support staff can review records and authorized operators can change account or customer status. Other roles can manage payment reversals, risk cases, reconciliation, audit history or event monitoring. The administrative lists display up to 100 records per view.

## Run locally

Use the [database setup](m2-core-banking.md), [Keycloak setup](m3-security.md) and [optional Kafka setup](m5-event-delivery.md). Start the backend from `backend` with `.\mvnw.cmd spring-boot:run`, and start the frontend with `npm.cmd run dev`. Run `.\mvnw.cmd -v` before building. The current POM selects Java 27, while the earlier M1–M5 verification was on Java 21.

### Startup on this workstation

The ignored file `backend/config/application.properties` supplies the local PostgreSQL settings for the separate `fincore_review` database. From `backend`, run `.\Start-Local.ps1` in PowerShell to check the database listener, start the project-local PostgreSQL cluster if needed, and launch Spring Boot. Running Maven directly requires a running database.

From the project root, check that the local PostgreSQL listener at port 55435 is running. If it is stopped, start the project-local cluster before launching the backend.

Stop the native PostgreSQL cluster before moving or renaming the checkout. If startup later reports that another server might be running, check the listener and `pg_ctl status`. Inspect `.tooling/m2-db17/postmaster.pid` for the recorded process ID and data path. Back up the marker only after confirming it points to the old path, its recorded process is gone, and the database port is not responding. Then rerun the launcher so PostgreSQL can recover and write a new marker.

```powershell
$tools = (Resolve-Path .tooling).Path
& "$tools\pgsql\bin\pg_isready.exe" -h 127.0.0.1 -p 55435
if ($LASTEXITCODE -ne 0) {
    & "$tools\pgsql\bin\pg_ctl.exe" -D "$tools\m2-db17" -l "$tools\m2-db17.log" -o '-h 127.0.0.1 -p 55435' -w start
}
```

Check `http://127.0.0.1:8081/api/v1/health` after startup. The [Keycloak instructions](m3-security.md) enable sign-in when you are ready to review the protected banking pages.

If startup reports that port 8081 is already in use, stop the previous backend with Ctrl+C in the terminal where it was launched, then start it again. The PowerShell launcher checks the default port before launching Maven when invoked without arguments.

Maven Wrapper passed 21 tests with native PostgreSQL and Kafka, including merchant replay, a compensating reversal, the statement, persisted Spring Batch reconciliation and an audited risk review. The Docker-backed database suite separately applied all seven migrations to fresh PostgreSQL; that run omitted the opt-in live Kafka test. Both frontend tests and the production bundle passed.
