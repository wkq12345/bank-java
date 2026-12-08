CREATE TABLE risk_case (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id uuid NOT NULL REFERENCES bank_transaction (id),
    rule_code text NOT NULL,
    rule_version integer NOT NULL,
    status text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'REVIEWED', 'DISMISSED', 'ESCALATED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    reviewed_by uuid REFERENCES identity_link (id),
    review_reason text,
    UNIQUE (transaction_id, rule_code, rule_version)
);

CREATE TABLE reconciliation_run (
    id uuid PRIMARY KEY,
    started_at timestamptz NOT NULL,
    balanced boolean NOT NULL,
    accounts_checked integer NOT NULL,
    report jsonb NOT NULL
);

ALTER TABLE audit_event ADD COLUMN reason text;
GRANT SELECT ON audit_event TO fincore_app;
GRANT INSERT (reason) ON audit_event TO fincore_app;
GRANT SELECT, INSERT ON risk_case, reconciliation_run TO fincore_app;
GRANT UPDATE (status, reviewed_by, review_reason) ON risk_case TO fincore_app;

CREATE FUNCTION public.manage_customer_status(customer_id uuid, enabled boolean) RETURNS boolean
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    WITH changed AS (
        UPDATE public.identity_link SET active = enabled WHERE id = customer_id
        AND EXISTS (SELECT 1 FROM public.customer c WHERE c.id = customer_id)
        RETURNING id
    )
    SELECT EXISTS (SELECT 1 FROM changed);
$$;

CREATE FUNCTION public.manage_account_status(account_id uuid, next_status text) RETURNS boolean
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    WITH changed AS (
        UPDATE public.bank_account SET status = next_status WHERE id = account_id AND (
            (status = 'ACTIVE' AND next_status = 'FROZEN') OR
            (status = 'FROZEN' AND next_status = 'ACTIVE') OR
            (status = 'ACTIVE' AND next_status = 'CLOSED' AND balance = 0 AND NOT EXISTS (
                SELECT 1 FROM public.merchant_payment p WHERE p.account_id = account_id AND p.status = 'PENDING'
            ))
        )
        RETURNING id
    )
    SELECT EXISTS (SELECT 1 FROM changed);
$$;

REVOKE ALL ON FUNCTION public.manage_customer_status(uuid, boolean) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.manage_account_status(uuid, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.manage_customer_status(uuid, boolean) TO fincore_app;
GRANT EXECUTE ON FUNCTION public.manage_account_status(uuid, text) TO fincore_app;
