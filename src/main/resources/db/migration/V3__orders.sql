-- Orders and what was ordered.
-- "eval" is copied from the customer: such orders may skip the delivery OTP.

CREATE TABLE orders (
    id              UUID PRIMARY KEY,
    customer_id     UUID           NOT NULL REFERENCES users (id),
    outlet_id       UUID           NOT NULL REFERENCES outlets (id),
    rider_id        UUID REFERENCES riders (id),
    status          TEXT           NOT NULL DEFAULT 'PLACED',
    payment_status  TEXT           NOT NULL DEFAULT 'PENDING',
    total_amount    NUMERIC(12, 2) NOT NULL,
    idempotency_key TEXT           NOT NULL,
    eval            BOOLEAN        NOT NULL DEFAULT FALSE,
    dropoff_point   geography(Point, 4326),
    cancel_reason   TEXT,
    delay_label     TEXT,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    accepted_at     TIMESTAMPTZ,
    ready_at        TIMESTAMPTZ,
    picked_up_at    TIMESTAMPTZ,
    delivered_at    TIMESTAMPTZ,
    cancelled_at    TIMESTAMPTZ,
    CONSTRAINT orders_one_per_key UNIQUE (customer_id, idempotency_key),
    CONSTRAINT orders_known_status CHECK (status IN
        ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT orders_known_payment CHECK (payment_status IN ('PENDING', 'PAID', 'FAILED', 'REFUND_PENDING')),
    CONSTRAINT orders_total_positive CHECK (total_amount > 0),
    CONSTRAINT orders_on_the_road_has_rider CHECK (status NOT IN ('PICKED_UP', 'DELIVERED') OR rider_id IS NOT NULL)
);

CREATE INDEX orders_outlet_idx ON orders (outlet_id, status);
CREATE INDEX orders_customer_idx ON orders (customer_id, created_at DESC);
-- Finds a rider's live orders for tracking.
CREATE INDEX orders_live_rider_idx ON orders (rider_id) WHERE status IN ('READY', 'PICKED_UP');

CREATE TABLE order_items (
    order_id UUID           NOT NULL REFERENCES orders (id),
    line     INTEGER        NOT NULL,
    name     TEXT           NOT NULL,
    price    NUMERIC(12, 2),
    quantity INTEGER        NOT NULL,
    PRIMARY KEY (order_id, line),
    CONSTRAINT order_items_quantity_positive CHECK (quantity > 0)
);
