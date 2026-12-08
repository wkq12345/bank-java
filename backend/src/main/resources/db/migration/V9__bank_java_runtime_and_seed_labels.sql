-- V2–V7 grant privileges to the original role. Renaming preserves its OID and ACLs.
ALTER ROLE fincore_app RENAME TO bank_java_app;

UPDATE merchant
SET display_name = CASE id
    WHEN '00000000-0000-0000-0000-000000000101' THEN 'bank-java Books'
    WHEN '00000000-0000-0000-0000-000000000102' THEN 'bank-java Cafe'
END
WHERE (id, display_name) IN (
    ('00000000-0000-0000-0000-000000000101', 'FinCore Books'),
    ('00000000-0000-0000-0000-000000000102', 'FinCore Cafe')
);
