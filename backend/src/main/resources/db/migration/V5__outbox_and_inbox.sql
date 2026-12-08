CREATE TABLE outbox_event (
    event_id uuid PRIMARY KEY,
    aggregate_id uuid NOT NULL REFERENCES bank_transaction (id),
    payload jsonb NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    next_attempt_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    attempts integer NOT NULL DEFAULT 0,
    claim_token uuid,
    claim_expires_at timestamptz,
    published_at timestamptz
);

CREATE INDEX outbox_pending ON outbox_event (next_attempt_at, event_id) WHERE published_at IS NULL;

CREATE TABLE consumer_receipt (
    consumer_name text NOT NULL,
    event_id uuid NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (consumer_name, event_id)
);

CREATE TABLE notification (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id uuid NOT NULL REFERENCES customer (id),
    event_id uuid NOT NULL,
    transaction_id uuid NOT NULL REFERENCES bank_transaction (id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    read_at timestamptz,
    UNIQUE (customer_id, event_id)
);

CREATE INDEX inbox_by_customer ON notification (customer_id, created_at DESC, id DESC);
GRANT SELECT, INSERT ON outbox_event, consumer_receipt, notification TO fincore_app;
GRANT UPDATE (attempts, next_attempt_at, claim_token, claim_expires_at, published_at) ON outbox_event TO fincore_app;
GRANT UPDATE (read_at) ON notification TO fincore_app;
