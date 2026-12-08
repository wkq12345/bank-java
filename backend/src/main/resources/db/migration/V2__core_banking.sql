CREATE TABLE customer (
    id uuid PRIMARY KEY,
    display_name text NOT NULL CHECK (length(btrim(display_name)) BETWEEN 1 AND 100)
);

CREATE TABLE ledger_account (
    id uuid PRIMARY KEY,
    code text NOT NULL UNIQUE,
    kind text NOT NULL CHECK (kind IN ('CUSTOMER', 'CLEARING'))
);

INSERT INTO ledger_account (id, code, kind)
VALUES ('00000000-0000-0000-0000-000000000001', 'SIMULATOR_CLEARING', 'CLEARING');

CREATE TABLE bank_account (
    id uuid PRIMARY KEY,
    customer_id uuid NOT NULL REFERENCES customer (id),
    ledger_account_id uuid NOT NULL UNIQUE REFERENCES ledger_account (id),
    transfer_reference uuid NOT NULL UNIQUE,
    status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    balance numeric(19,2) NOT NULL DEFAULT 0 CHECK (balance BETWEEN 0 AND 99999999999999999.99)
);

CREATE INDEX bank_account_by_customer ON bank_account (customer_id, id);

CREATE TABLE bank_transaction (
    id uuid PRIMARY KEY,
    operation text NOT NULL,
    debit_account_id uuid REFERENCES bank_account (id),
    credit_account_id uuid REFERENCES bank_account (id),
    amount numeric(19,2) NOT NULL CHECK (amount BETWEEN 0.01 AND 99999999999999999.99),
    posted_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (
        (operation = 'DEPOSIT' AND debit_account_id IS NULL AND credit_account_id IS NOT NULL)
        OR (operation = 'WITHDRAWAL' AND debit_account_id IS NOT NULL AND credit_account_id IS NULL)
        OR (operation = 'TRANSFER' AND debit_account_id IS NOT NULL AND credit_account_id IS NOT NULL
            AND debit_account_id <> credit_account_id)
    )
);

CREATE INDEX posted_by_debit ON bank_transaction (debit_account_id, posted_at DESC, id DESC);
CREATE INDEX posted_by_credit ON bank_transaction (credit_account_id, posted_at DESC, id DESC);

CREATE TABLE ledger_journal (
    id uuid PRIMARY KEY REFERENCES bank_transaction (id)
);

ALTER TABLE bank_transaction ADD CONSTRAINT transaction_requires_journal
    FOREIGN KEY (id) REFERENCES ledger_journal (id) DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE ledger_entry (
    journal_id uuid NOT NULL REFERENCES ledger_journal (id),
    ledger_account_id uuid NOT NULL REFERENCES ledger_account (id),
    side text NOT NULL CHECK (side IN ('DEBIT', 'CREDIT')),
    amount numeric(19,2) NOT NULL CHECK (amount BETWEEN 0.01 AND 99999999999999999.99),
    PRIMARY KEY (journal_id, side),
    UNIQUE (journal_id, ledger_account_id)
);

CREATE INDEX ledger_entry_by_account ON ledger_entry (ledger_account_id);

CREATE FUNCTION public.reject_posted_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    RAISE EXCEPTION 'Posted financial records are immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER immutable_transaction BEFORE UPDATE OR DELETE ON bank_transaction
    FOR EACH ROW EXECUTE FUNCTION public.reject_posted_mutation();
CREATE TRIGGER immutable_journal BEFORE UPDATE OR DELETE ON ledger_journal
    FOR EACH ROW EXECUTE FUNCTION public.reject_posted_mutation();
CREATE TRIGGER immutable_entry BEFORE UPDATE OR DELETE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION public.reject_posted_mutation();

CREATE FUNCTION public.open_bank_account(account_id uuid, owner_id uuid, reference uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    INSERT INTO public.ledger_account (id, code, kind)
    VALUES (account_id, account_id::text, 'CUSTOMER');

    INSERT INTO public.bank_account (id, customer_id, ledger_account_id, transfer_reference)
    VALUES (account_id, owner_id, account_id, reference);
    RETURN account_id;
END;
$$;

CREATE FUNCTION public.lock_bank_accounts(debit_id uuid, credit_id uuid) RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    locked_count integer;
BEGIN
    PERFORM id FROM public.bank_account
        WHERE id IN (debit_id, credit_id) ORDER BY id FOR UPDATE;
    GET DIAGNOSTICS locked_count = ROW_COUNT;
    RETURN locked_count;
END;
$$;

CREATE FUNCTION public.post_bank_transaction(
    operation_id uuid, operation_type text, debit_id uuid, credit_id uuid, movement numeric
) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    clearing_id constant uuid := '00000000-0000-0000-0000-000000000001';
    debit_ledger uuid := clearing_id;
    credit_ledger uuid := clearing_id;
BEGIN
    IF movement IS NULL OR movement NOT BETWEEN 0.01 AND 99999999999999999.99
            OR movement <> trunc(movement, 2) THEN
        RAISE EXCEPTION 'Invalid exact movement amount' USING ERRCODE = '23514';
    END IF;

    PERFORM public.lock_bank_accounts(debit_id, credit_id);
    INSERT INTO public.bank_transaction (id, operation, debit_account_id, credit_account_id, amount)
    VALUES (operation_id, operation_type, debit_id, credit_id, movement);

    IF debit_id IS NOT NULL THEN
        UPDATE public.bank_account SET balance = balance - movement
        WHERE id = debit_id AND status = 'ACTIVE'
        RETURNING ledger_account_id INTO STRICT debit_ledger;
    END IF;
    IF credit_id IS NOT NULL THEN
        UPDATE public.bank_account SET balance = balance + movement
        WHERE id = credit_id AND status = 'ACTIVE'
        RETURNING ledger_account_id INTO STRICT credit_ledger;
    END IF;

    INSERT INTO public.ledger_journal (id) VALUES (operation_id);
    INSERT INTO public.ledger_entry (journal_id, ledger_account_id, side, amount)
    VALUES (operation_id, debit_ledger, 'DEBIT', movement),
           (operation_id, credit_ledger, 'CREDIT', movement);
    RETURN operation_id;
END;
$$;

REVOKE ALL ON FUNCTION public.reject_posted_mutation() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.open_bank_account(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.lock_bank_accounts(uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.post_bank_transaction(uuid, text, uuid, uuid, numeric) FROM PUBLIC;

GRANT USAGE ON SCHEMA public TO fincore_app;
GRANT SELECT ON simulation_settings, customer, bank_account, bank_transaction,
    ledger_account, ledger_journal, ledger_entry TO fincore_app;
GRANT INSERT (id, display_name), UPDATE (display_name) ON customer TO fincore_app;
GRANT EXECUTE ON FUNCTION public.open_bank_account(uuid, uuid, uuid) TO fincore_app;
GRANT EXECUTE ON FUNCTION public.lock_bank_accounts(uuid, uuid) TO fincore_app;
GRANT EXECUTE ON FUNCTION public.post_bank_transaction(uuid, text, uuid, uuid, numeric) TO fincore_app;
