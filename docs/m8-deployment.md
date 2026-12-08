# M8 Deployment and Operations

The local release uses Docker Compose, an isolated project name and persistent volumes. Only the Caddy frontend and Grafana are published on the host loopback interface. PostgreSQL, Kafka and Keycloak have no direct host port in this stack. Caddy forwards OIDC requests under `/auth/`. Spring and Prometheus share the proxy network namespace for the loopback management listener. The backend runs as a non-root user.

The app displays the bank-java name. Use the existing `fincore-release` Compose project and `fincore` Keycloak realm when working with an existing local installation. Docker uses the project identifier to locate persistent volumes, and the realm identifier is part of the OIDC issuer used to map users to their accounts.

## Run the local release

From the project root in PowerShell, prepare an ignored environment file on the first run. Retain its values while the release volumes exist, since database and Keycloak initialization run only on an empty volume.

```powershell
$tools = (New-Item -ItemType Directory -Force .tooling).FullName
$secrets = Join-Path $tools 'release.env'
if (!(Test-Path $secrets)) {
    'FINCORE_FLYWAY_PASSWORD', 'FINCORE_DB_PASSWORD', 'FINCORE_OIDC_CLIENT_SECRET',
    'FINCORE_KEYCLOAK_ADMIN_PASSWORD', 'FINCORE_GRAFANA_PASSWORD' |
        ForEach-Object { "$_=" + [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N') } |
        Set-Content -Encoding ascii $secrets
}
$compose = @('compose', '--env-file', $secrets, '-p', 'fincore-release',
    '-f', 'deploy/compose/compose.yaml', '-f', 'deploy/compose/stack.yaml')
docker @compose config --quiet
docker @compose up -d --build
Invoke-RestMethod http://127.0.0.1:15173/api/v1/health
```

Use `http://127.0.0.1:15173/` for the application and `http://127.0.0.1:15300/` for Grafana. Grafana and Keycloak use the local administrative username `fincore-admin` with their respective generated passwords. In Grafana open **bank-java local operations**. The dashboard shows scrape health, request rates by HTTP status, and JVM heap. Spring console logs use ECS JSON in Compose. Stop with `docker @compose stop` to retain all volumes.

### Try the customer and admin portals

Open [the local Compose app](http://127.0.0.1:15173/) and select **Sign in or register**. New registrations receive the customer role and can open an account. For staff access, create a named user in the `fincore` Keycloak realm and assign only the required staff roles under **Role mapping**. For example, `payments-operator` grants the ability to review payments and submit a reversal with a reason. Sign out before switching accounts, or use a separate browser profile. A standalone backend started without Keycloak configuration provides health and API documentation.

### What the deployment is validating

- The Maven Wrapper pins the same Maven release on Windows and Linux. It verifies the ZIP or tar.gz checksum according to the archive it downloads. The backend image compiles with the Java version declared in the POM and runs the resulting Spring Boot JAR as a non-root user.
- Caddy's health check waits for Keycloak's OIDC discovery response before Spring starts. Spring uses that response to load the provider endpoints and signing key location. This startup dependency is independent of Kafka's asynchronous role in financial posting.
- Prometheus uses the Spring management listener inside the shared network namespace. The public-facing proxy only passes the selected application, identity and documentation paths.

## Tests and recovery

The GitHub Actions workflow defines separate backend and frontend jobs. The backend runs Maven with PostgreSQL Testcontainers and a Kafka service. The frontend runs npm's locked install, Vitest and the production build. Hosted execution requires a repository and a runner.

For the browser smoke, point `FINCORE_PLAYWRIGHT_MODULE` to a local installation of Playwright Core and run `node tests/e2e/compose-smoke.cjs` with Edge installed. The smoke creates a synthetic customer and account, checks the statement and inbox, and logs out. To run k6 through the same flow, set `FINCORE_LOAD_EXE`, `FINCORE_OIDC_CLIENT_SECRET` and a test duration. The k6 script uses a 70/30 read/deposit mix for one disposable account. The browser harness passes the test account's short-lived tokens to its k6 child process. Each active virtual user refreshes its access token before expiration. The read and write latency metrics count banking requests only. The total HTTP error metric also counts refresh requests. [Keycloak Server Administration Guide](https://www.keycloak.org/docs/latest/server_admin/index.html)

```powershell
npm.cmd install --prefix "$tools\browser-check" --no-save --ignore-scripts playwright-core@1.65.2
$env:FINCORE_PLAYWRIGHT_MODULE = "$tools\browser-check\node_modules\playwright-core"
$env:FINCORE_LOAD_EXE = "$tools\k6-v2.1.0-windows-amd64\k6.exe"
$env:FINCORE_OIDC_CLIENT_SECRET = (Get-Content $secrets | ConvertFrom-StringData).FINCORE_OIDC_CLIENT_SECRET
$env:FINCORE_LOAD_DURATION = '30s'
$env:FINCORE_LOAD_RATE = '20'
node tests/e2e/compose-smoke.cjs
```

For the sustained scenario, set `FINCORE_LOAD_DURATION=15m` and `FINCORE_LOAD_VUS=25` in the same process environment. Keep the 20 requests/sec setting. Use a separate release database with synthetic data.

Use `pg_dump -Fc` for an application database backup and `pg_restore --exit-on-error` into a fresh database. Restore using the migration identity, create the restricted runtime login beforehand, then verify the fixture counts, journal balance, account projection and reversal links. Back up Keycloak data separately to preserve user identities and retain service secrets securely.

After the smoke, run `./deploy/compose/Verify-Restore.ps1` from PowerShell while financial writers are idle. It creates a fresh restore database, compares financial counts and balances, and saves the dump under `.tooling/`. The original database remains in service.

## Verified results

The release ran on Docker Desktop with 12 logical CPUs and 7.43 GiB of VM memory. The browser smoke completed Keycloak registration, S256 PKCE, account provisioning, deposit, payment, statement download, notification handling and logout. Prometheus reported `up=1` and Grafana returned the provisioned dashboard.

Maven verified 21 backend tests with fresh PostgreSQL Testcontainers and a native Kafka 4.4.0 broker, with zero skipped or failed. The frontend passed both Vitest tests and its production build. Terraform validation and one mocked plan test passed. The GitHub workflow has yet to execute on a hosted runner.

| k6 2.1.0 sample | Completed requests | Read p95 | Write p95 | HTTP failures | Dropped iterations |
|---|---:|---:|---:|---:|---:|
| 20/s, 30 s, 10 preallocated VUs | 601 | 11.22 ms | 20.06 ms | 0 | 0 |
| 60/s, 30 s, 10 preallocated VUs | 1,797 | 31.50 ms | 65.19 ms | 0 | 3 |
| 60/s, 30 s, 25 preallocated VUs | 1,800 | 6.40 ms | 12.91 ms | 0 | 0 |
| 20/s, 15 min, 25 preallocated VUs | 18,000 banking requests plus 75 token refreshes | 7.32 ms | 15.70 ms | 0 | 0 |

The first stress sample missed the zero-drop threshold. The rerun increased preallocated VUs without changing the server configuration. The 15-minute scenario met its local duration, rate, latency and error thresholds on one account. The larger dataset and hosting recovery targets remain unverified.

The post-load PostgreSQL 17.12 restore preserved 1,263 transactions, 1,263 journals, 2,526 entries, three payments and 1,260 idempotency records. Balance digests matched, with zero unbalanced journals, balance differences or invalid reversal links. The dump, restore and comparison completed in 2.35 seconds on this fixture.

The sustained workload included 12,600 reads and 5,400 one-cent deposits. The benchmark account finished at MYR 71.50, matching its MYR 17.50 start plus MYR 54.00 in deposits.

After the 15-minute run, the same PostgreSQL drill preserved 6,665 transactions and journals, 13,330 ledger entries, four payments and 6,661 idempotency results. It found zero unbalanced journals, balance differences or invalid reversal links. The dump, restore and comparison took 3.06 seconds. This is a local fixture measurement.

## AWS review boundary

The Terraform configuration is a private EC2 host for a single-node, synthetic demo. It requires an existing subnet with outbound HTTPS, an approved Linux AMI containing Docker Compose and Systems Manager Agent, and an existing Session Manager instance profile. The host requires IMDSv2 and retains its encrypted EBS disk at termination. After approval, the operator would start the Compose release on the host and forward its frontend port through AWS Systems Manager.

Run `terraform init -backend=false`, `terraform validate` and `terraform test` from `infra/terraform` for local validation. The tests use a mocked AWS provider and require no AWS credentials. A live plan, application rollout, backup retention policy and cost review still require an approved AWS environment. [AWS Session Manager port forwarding](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-sessions-start.html#sessions-start-port-forwarding)
