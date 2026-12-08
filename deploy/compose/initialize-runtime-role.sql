\getenv app_password BANK_JAVA_DB_PASSWORD
-- V2–V7 grant to this role. V9 renames it while preserving its privileges.
SELECT format('CREATE ROLE fincore_app LOGIN PASSWORD %L', :'app_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'fincore_app')
\gexec
