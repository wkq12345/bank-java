$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$secrets = Join-Path $project '.env'
$name = 'bank_java_restore_' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$remoteArchive = "/tmp/$name.dump"
$localArchive = Join-Path $project ".tooling/$name.dump"
$compose = @('compose', '--env-file', $secrets, '-p', 'bank-java-release',
    '-f', (Join-Path $PSScriptRoot 'compose.yaml'), '-f', (Join-Path $PSScriptRoot 'stack.yaml'))

function Invoke-Postgres {
    docker @compose exec -T postgres @args
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL verification command failed: $($args[0])" }
}

$started = Get-Date
Invoke-Postgres pg_dump -U bank_java_owner -Fc -f $remoteArchive bank_java
Invoke-Postgres createdb -U bank_java_owner $name
Invoke-Postgres pg_restore -U bank_java_owner -d $name --exit-on-error $remoteArchive
docker @compose cp "postgres:$remoteArchive" $localArchive
if ($LASTEXITCODE -ne 0) { throw 'Could not retain the verified backup in .tooling' }

$sql = @'
SELECT
 (SELECT count(*) FROM bank_transaction) AS transactions,
 (SELECT count(*) FROM ledger_journal) AS journals,
 (SELECT count(*) FROM ledger_entry) AS entries,
 (SELECT count(*) FROM merchant_payment) AS payments,
 (SELECT count(*) FROM idempotency_record) AS idempotency_records,
 (SELECT count(*) FROM (
   SELECT j.id FROM ledger_journal j LEFT JOIN ledger_entry e ON e.journal_id = j.id
   GROUP BY j.id HAVING count(e.side) <> 2 OR sum(CASE WHEN e.side='CREDIT' THEN e.amount ELSE -e.amount END) <> 0
 ) invalid) AS unbalanced_journals,
 (SELECT count(*) FROM (
   SELECT a.id FROM bank_account a LEFT JOIN ledger_entry e ON e.ledger_account_id = a.ledger_account_id
   GROUP BY a.id, a.balance HAVING a.balance <> coalesce(sum(CASE WHEN e.side='CREDIT' THEN e.amount ELSE -e.amount END),0)
 ) drift) AS balance_drift,
 (SELECT count(*) FROM bank_transaction r LEFT JOIN bank_transaction original ON original.id = r.reversal_of_id
   WHERE r.operation = 'REVERSAL' AND (original.id IS NULL OR r.amount <> original.amount)) AS invalid_reversals,
 (SELECT md5(coalesce(string_agg(id::text || ':' || balance::text, ',' ORDER BY id),'')) FROM bank_account) AS balance_digest
'@
$query = "SELECT row_to_json(result) FROM ($sql) result"
$expected = Invoke-Postgres psql -U bank_java_owner -d bank_java -v ON_ERROR_STOP=1 -Atqc $query
$actual = Invoke-Postgres psql -U bank_java_owner -d $name -v ON_ERROR_STOP=1 -Atqc $query
if ($expected -ne $actual) { throw 'The restored data differs from the source. Run with financial writers idle.' }
$row = $actual | ConvertFrom-Json
if ($row.transactions -lt 1 -or $row.unbalanced_journals -or $row.balance_drift -or $row.invalid_reversals) {
    throw 'The restore needs a populated fixture with valid financial records.'
}
$row | Add-Member -NotePropertyName restore_database -NotePropertyValue $name
$row | Add-Member -NotePropertyName seconds -NotePropertyValue ([math]::Round(((Get-Date) - $started).TotalSeconds, 2))
$row | ConvertTo-Json
