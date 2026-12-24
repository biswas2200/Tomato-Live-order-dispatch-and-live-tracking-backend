-- Offers of an order to one rider at a time, and the queue of orders that need a rider.

CREATE TABLE offers (
    id         UUID PRIMARY KEY,
    order_id   UUID        NOT NULL REFERENCES orders (id),
    rider_id   UUID        NOT NULL REFERENCES riders (id),
    status     TEXT        NOT NULL DEFAULT 'OFFERED',
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT offers_known_status CHECK (status IN ('OFFERED', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'WITHDRAWN'))
);

-- The database itself allows only one live offer, and only one accepted offer, per order.
CREATE UNIQUE INDEX offers_one_live_per_order ON offers (order_id) WHERE status = 'OFFERED';
CREATE UNIQUE INDEX offers_one_accepted_per_order ON offers (order_id) WHERE status = 'ACCEPTED';
CREATE INDEX offers_order_idx ON offers (order_id, rider_id);
CREATE INDEX offers_live_rider_idx ON offers (rider_id) WHERE status = 'OFFERED';
CREATE INDEX offers_deadline_idx ON offers (expires_at) WHERE status = 'OFFERED';

CREATE TABLE dispatch_jobs (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id   UUID        NOT NULL REFERENCES orders (id),
    status     TEXT        NOT NULL DEFAULT 'PENDING',
    radius_m   INTEGER     NOT NULL,
    run_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT dispatch_jobs_known_status CHECK (status IN ('PENDING', 'DONE'))
);

CREATE UNIQUE INDEX dispatch_jobs_one_pending_per_order ON dispatch_jobs (order_id) WHERE status = 'PENDING';
CREATE INDEX dispatch_jobs_queue_idx ON dispatch_jobs (run_at) WHERE status = 'PENDING';
