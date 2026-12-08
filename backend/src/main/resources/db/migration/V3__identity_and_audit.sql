CREATE TABLE identity_link (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    issuer text NOT NULL,
    subject text NOT NULL,
    active boolean NOT NULL DEFAULT true,
    UNIQUE (issuer, subject)
);

CREATE TABLE audit_event (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid,
    action text NOT NULL,
    target_id uuid,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX audit_actor_time ON audit_event (actor_id, occurred_at DESC);
CREATE TRIGGER immutable_audit BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION public.reject_posted_mutation();

GRANT SELECT ON identity_link TO fincore_app;
GRANT INSERT (issuer, subject) ON identity_link TO fincore_app;
GRANT INSERT (actor_id, action, target_id) ON audit_event TO fincore_app;

CREATE FUNCTION public.freeze_bank_account(account_id uuid, owner_id uuid) RETURNS boolean
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    WITH changed AS (
        UPDATE public.bank_account SET status = 'FROZEN'
        WHERE id = account_id AND customer_id = owner_id AND status = 'ACTIVE'
        RETURNING id
    )
    SELECT EXISTS (SELECT 1 FROM changed);
$$;

REVOKE ALL ON FUNCTION public.freeze_bank_account(uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.freeze_bank_account(uuid, uuid) TO fincore_app;
