-- Two orders of one outlet that one rider delivers on one trip.
ALTER TABLE orders
    ADD COLUMN trip_id   UUID,
    ADD COLUMN trip_stop SMALLINT,
    ADD CONSTRAINT orders_trip_is_complete CHECK ((trip_id IS NULL) = (trip_stop IS NULL)),
    ADD CONSTRAINT orders_trip_has_two_stops CHECK (trip_stop BETWEEN 1 AND 2);

CREATE UNIQUE INDEX orders_one_order_per_stop ON orders (trip_id, trip_stop) WHERE trip_id IS NOT NULL;
