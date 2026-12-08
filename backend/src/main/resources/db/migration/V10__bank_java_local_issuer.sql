-- The local Keycloak migration renames the existing realm in place, preserving user subjects.
-- Keep identity UUIDs intact so customer ownership and financial records retain their links.
UPDATE identity_link
SET issuer = 'http://127.0.0.1:15173/auth/realms/bank-java'
WHERE issuer = 'http://127.0.0.1:15173/auth/realms/fincore';
