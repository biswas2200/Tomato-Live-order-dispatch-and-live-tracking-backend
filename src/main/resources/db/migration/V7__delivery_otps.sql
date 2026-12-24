-- The delivery code of an order. Only a keyed hash is stored, never the code.
-- A resend overwrites the row.
CREATE TABLE delivery_otps (
    order_id     UUID PRIMARY KEY REFERENCES orders (id),
    otp_hash     TEXT        NOT NULL,
    issued_at    TIMESTAMPTZ NOT NULL,
    expires_at   TIMESTAMPTZ NOT NULL,
    attempts     INTEGER     NOT NULL DEFAULT 0,
    resend_count INTEGER     NOT NULL DEFAULT 0,
    used_at      TIMESTAMPTZ,
    CONSTRAINT delivery_otps_attempts CHECK (attempts BETWEEN 0 AND 3),
    CONSTRAINT delivery_otps_resends CHECK (resend_count BETWEEN 0 AND 3)
);
