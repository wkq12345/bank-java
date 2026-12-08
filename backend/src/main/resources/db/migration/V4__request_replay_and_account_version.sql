CREATE TABLE idempotency_record (
    owner_id uuid NOT NULL REFERENCES identity_link (id),
    operation text NOT NULL,
    client_key varchar(128) NOT NULL,
    fingerprint varchar(64) NOT NULL,
    result_id uuid REFERENCES bank_transaction (id),
    PRIMARY KEY (owner_id, operation, client_key)
);

GRANT SELECT, INSERT ON idempotency_record TO fincore_app;
GRANT UPDATE (result_id) ON idempotency_record TO fincore_app;

ALTER TABLE bank_account ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE bank_account ADD COLUMN label varchar(80) NOT NULL DEFAULT 'Simulated account'
    CHECK (length(btrim(label)) > 0);

CREATE FUNCTION public.increment_account_version() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    NEW.version := OLD.version + 1;
    RETURN NEW;
END;
$$;

CREATE TRIGGER account_version_before_update BEFORE UPDATE ON bank_account
    FOR EACH ROW EXECUTE FUNCTION public.increment_account_version();

CREATE FUNCTION public.rename_bank_account(account_id uuid, owner_id uuid, expected_version bigint, new_label text)
RETURNS boolean LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    WITH changed AS (
        UPDATE public.bank_account SET label = new_label
        WHERE id = account_id AND customer_id = owner_id AND version = expected_version
        RETURNING id
    )
    SELECT EXISTS (SELECT 1 FROM changed);
$$;

REVOKE ALL ON FUNCTION public.increment_account_version() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.rename_bank_account(uuid, uuid, bigint, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.rename_bank_account(uuid, uuid, bigint, text) TO fincore_app;
