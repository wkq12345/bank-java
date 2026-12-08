\getenv app_password FINCORE_DB_PASSWORD
SELECT format('CREATE ROLE fincore_app LOGIN PASSWORD %L', :'app_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'fincore_app')
\gexec
