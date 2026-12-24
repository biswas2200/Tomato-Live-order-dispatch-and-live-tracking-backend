-- One row per rider: the current position only, no history.
-- last_seen_at is not indexed on purpose. When a rider stands still, Postgres
-- can then update the row in place without touching any index. The free space
-- kept by fillfactor makes room for that.
CREATE TABLE rider_locations (
    rider_id     UUID PRIMARY KEY REFERENCES riders (id),
    position     geography(Point, 4326) NOT NULL,
    speed_mps    DOUBLE PRECISION,
    recorded_at  TIMESTAMPTZ            NOT NULL,
    last_seen_at TIMESTAMPTZ            NOT NULL
) WITH (fillfactor = 70);

CREATE INDEX rider_locations_position_idx ON rider_locations USING GIST (position);
