-- People, outlets and fleets.
-- A fleet is the group of riders that may serve an outlet. A normal outlet has
-- its own fleet. Test outlets created together share one (eval = true).

CREATE TABLE fleets (
    id         UUID PRIMARY KEY,
    eval       BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE outlets (
    id         UUID PRIMARY KEY,
    fleet_id   UUID                   NOT NULL REFERENCES fleets (id),
    name       TEXT                   NOT NULL,
    location   geography(Point, 4326) NOT NULL,
    created_at TIMESTAMPTZ            NOT NULL DEFAULT now()
);

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    role          TEXT        NOT NULL,
    email         TEXT        NOT NULL,
    password_hash TEXT        NOT NULL,
    name          TEXT        NOT NULL,
    outlet_id     UUID REFERENCES outlets (id),
    eval          BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT users_email_key UNIQUE (email),
    CONSTRAINT users_email_lower_case CHECK (email = lower(email)),
    CONSTRAINT users_known_role CHECK (role IN ('CUSTOMER', 'RIDER', 'OUTLET_STAFF', 'ADMIN')),
    CONSTRAINT users_staff_has_outlet CHECK (role <> 'OUTLET_STAFF' OR outlet_id IS NOT NULL)
);

-- A rider's id is their user id, so the token's subject matches the rider path.
CREATE TABLE riders (
    id              UUID PRIMARY KEY REFERENCES users (id),
    fleet_id        UUID    NOT NULL REFERENCES fleets (id),
    outlet_id       UUID REFERENCES outlets (id),
    approval_status TEXT    NOT NULL DEFAULT 'PENDING',
    capacity        INTEGER NOT NULL,
    active_count    INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT riders_known_approval CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT riders_capacity_positive CHECK (capacity > 0),
    CONSTRAINT riders_active_not_negative CHECK (active_count >= 0),
    CONSTRAINT riders_active_within_capacity CHECK (active_count <= capacity)
);

CREATE INDEX riders_fleet_idx ON riders (fleet_id, approval_status);
CREATE INDEX outlets_fleet_idx ON outlets (fleet_id);
