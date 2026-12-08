ALTER TABLE ledger_account DROP CONSTRAINT ledger_account_kind_check;
ALTER TABLE ledger_account ADD CONSTRAINT ledger_account_kind_check
    CHECK (kind IN ('CUSTOMER', 'CLEARING', 'MERCHANT'));

CREATE TABLE merchant (
    id uuid PRIMARY KEY,
    display_name text NOT NULL,
    ledger_account_id uuid NOT NULL UNIQUE REFERENCES ledger_account (id),
    active boolean NOT NULL DEFAULT true
);

INSERT INTO ledger_account (id, code, kind) VALUES
    ('00000000-0000-0000-0000-000000000011', 'SIMULATED_BOOKSHOP', 'MERCHANT'),
    ('00000000-0000-0000-0000-000000000012', 'SIMULATED_CAFE', 'MERCHANT');
INSERT INTO merchant (id, display_name, ledger_account_id) VALUES
    ('00000000-0000-0000-0000-000000000101', 'FinCore Demo Books', '00000000-0000-0000-0000-000000000011'),
    ('00000000-0000-0000-0000-000000000102', 'FinCore Demo Cafe', '00000000-0000-0000-0000-000000000012');

CREATE TABLE merchant_payment (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES customer (id),
    merchant_id uuid NOT NULL REFERENCES merchant (id),
    account_id uuid NOT NULL REFERENCES bank_account (id),
    client_key varchar(128) NOT NULL,
    amount numeric(19,2) NOT NULL CHECK (amount BETWEEN 0.01 AND 99999999999999999.99),
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','POSTED','REJECTED','REVERSED')),
    rejection_code text,
    reversal_id uuid UNIQUE,
    reversal_key varchar(128),
    reversal_reason text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (owner_id, client_key),
    CHECK ((status = 'REJECTED') = (rejection_code IS NOT NULL)),
    CHECK ((status = 'REVERSED') = (reversal_id IS NOT NULL AND reversal_key IS NOT NULL AND reversal_reason IS NOT NULL))
);

ALTER TABLE bank_transaction ADD COLUMN payment_id uuid REFERENCES merchant_payment (id);
ALTER TABLE bank_transaction ADD COLUMN reversal_of_id uuid UNIQUE REFERENCES bank_transaction (id);
ALTER TABLE bank_transaction DROP CONSTRAINT bank_transaction_check;
ALTER TABLE bank_transaction ADD CONSTRAINT valid_posting_shape CHECK (
    (payment_id IS NULL AND reversal_of_id IS NULL AND (
        (operation = 'DEPOSIT' AND debit_account_id IS NULL AND credit_account_id IS NOT NULL)
        OR (operation = 'WITHDRAWAL' AND debit_account_id IS NOT NULL AND credit_account_id IS NULL)
        OR (operation = 'TRANSFER' AND debit_account_id IS NOT NULL AND credit_account_id IS NOT NULL
            AND debit_account_id <> credit_account_id)))
    OR (payment_id IS NOT NULL AND operation = 'PAYMENT' AND payment_id = id AND reversal_of_id IS NULL
        AND debit_account_id IS NOT NULL AND credit_account_id IS NULL)
    OR (payment_id IS NOT NULL AND operation = 'REVERSAL' AND reversal_of_id IS NOT NULL AND reversal_of_id = payment_id
        AND debit_account_id IS NULL AND credit_account_id IS NOT NULL)
);

ALTER TABLE merchant_payment ADD CONSTRAINT payment_reversal_exists
    FOREIGN KEY (reversal_id) REFERENCES bank_transaction (id);

-- Both public posting paths pass through this single restricted journal writer.
CREATE FUNCTION public.write_financial_posting(operation_id uuid, operation_type text, debit_id uuid, credit_id uuid,
    movement numeric, payment uuid, original uuid, alternate_ledger uuid) RETURNS uuid
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    default_ledger constant uuid := '00000000-0000-0000-0000-000000000001';
    debit_ledger uuid := coalesce(alternate_ledger, default_ledger);
    credit_ledger uuid := coalesce(alternate_ledger, default_ledger);
BEGIN
    IF movement IS NULL OR movement NOT BETWEEN 0.01 AND 99999999999999999.99
            OR movement <> trunc(movement, 2) THEN
        RAISE EXCEPTION 'Invalid exact movement amount' USING ERRCODE = '23514';
    END IF;
    PERFORM public.lock_bank_accounts(debit_id, credit_id);
    INSERT INTO public.bank_transaction (id, operation, debit_account_id, credit_account_id, amount,
        payment_id, reversal_of_id)
    VALUES (operation_id, operation_type, debit_id, credit_id, movement, payment, original);
    IF debit_id IS NOT NULL THEN
        UPDATE public.bank_account SET balance = balance - movement WHERE id = debit_id AND status = 'ACTIVE'
        RETURNING ledger_account_id INTO STRICT debit_ledger;
    END IF;
    IF credit_id IS NOT NULL THEN
        UPDATE public.bank_account SET balance = balance + movement WHERE id = credit_id AND status = 'ACTIVE'
        RETURNING ledger_account_id INTO STRICT credit_ledger;
    END IF;
    INSERT INTO public.ledger_journal (id) VALUES (operation_id);
    INSERT INTO public.ledger_entry (journal_id, ledger_account_id, side, amount)
    VALUES (operation_id, debit_ledger, 'DEBIT', movement), (operation_id, credit_ledger, 'CREDIT', movement);
    RETURN operation_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.post_bank_transaction(
    operation_id uuid, operation_type text, debit_id uuid, credit_id uuid, movement numeric
) RETURNS uuid LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    SELECT public.write_financial_posting(operation_id, operation_type, debit_id, credit_id, movement, NULL, NULL, NULL);
$$;

CREATE FUNCTION public.post_merchant_transaction(operation_id uuid, payment_id uuid, reverse boolean) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    source_account uuid;
    payable_ledger uuid;
    movement numeric;
BEGIN
    SELECT p.account_id, m.ledger_account_id, p.amount INTO STRICT source_account, payable_ledger, movement
    FROM public.merchant_payment p JOIN public.merchant m ON m.id = p.merchant_id
    JOIN public.bank_account a ON a.id = p.account_id AND a.customer_id = p.owner_id
    WHERE p.id = payment_id AND ((reverse AND p.status = 'POSTED') OR
        (NOT reverse AND m.active AND p.status = 'PENDING' AND p.id = operation_id))
    FOR UPDATE OF p;
    IF reverse THEN
        RETURN public.write_financial_posting(operation_id, 'REVERSAL', NULL, source_account, movement,
            payment_id, payment_id, payable_ledger);
    END IF;
    RETURN public.write_financial_posting(operation_id, 'PAYMENT', source_account, NULL, movement,
        payment_id, NULL, payable_ledger);
END;
$$;

REVOKE ALL ON FUNCTION public.write_financial_posting(uuid, text, uuid, uuid, numeric, uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.post_merchant_transaction(uuid, uuid, boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.post_merchant_transaction(uuid, uuid, boolean) TO fincore_app;
GRANT SELECT ON merchant, merchant_payment TO fincore_app;
GRANT INSERT (id, owner_id, merchant_id, account_id, client_key, amount),
    UPDATE (status, rejection_code, reversal_id, reversal_key, reversal_reason) ON merchant_payment TO fincore_app;
