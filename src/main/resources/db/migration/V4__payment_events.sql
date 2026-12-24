-- Every processed webhook event, so that a replay can be recognised.
CREATE TABLE payment_events (
    event_id    TEXT PRIMARY KEY,
    event_type  TEXT        NOT NULL,
    order_id    UUID,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
