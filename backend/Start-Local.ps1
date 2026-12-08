$ErrorActionPreference = 'Stop'
$tools = Join-Path (Split-Path -Parent $PSScriptRoot) '.tooling'
$cluster = Join-Path $tools 'm2-db17'
$pg = Join-Path $tools 'pgsql/bin'
$config = Join-Path $PSScriptRoot 'config/application.properties'
$jdbc = 'spring.datasource.url=jdbc:postgresql://127.0.0.1:55435/fincore_review'

if ($args.Count -eq 0) {
    $listeners = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    if ($listeners.Port -contains 8081) {
        throw 'Port 8081 is already in use. If bank-java is running in another terminal, stop it there with Ctrl+C and rerun this command.'
    }
}

if (!(Test-Path (Join-Path $cluster 'PG_VERSION')) -or !(Test-Path (Join-Path $pg 'pg_ctl.exe')) -or
    !(Test-Path $config) -or !(Select-String -Path $config -SimpleMatch -Quiet $jdbc)) {
    throw 'The native FinCore review setup is missing or uses a different database. See docs/m6-advanced-banking.md.'
}

& "$pg/pg_isready.exe" -h 127.0.0.1 -p 55435 -q
if ($LASTEXITCODE -ne 0) {
    # Windows PowerShell can turn redirected pg_ctl warnings into errors even when startup succeeds.
    $previousErrorAction = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & "$pg/pg_ctl.exe" -D $cluster -l (Join-Path $tools 'm2-db17.log') -o '-h 127.0.0.1 -p 55435' -w start
        $startResult = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousErrorAction
    }
    if ($startResult -ne 0) {
        throw 'Local PostgreSQL could not start. Check .tooling/m2-db17.log and the native startup section in docs/m6-advanced-banking.md.'
    }
}

Push-Location $PSScriptRoot
try {
    & .\mvnw.cmd spring-boot:run @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
