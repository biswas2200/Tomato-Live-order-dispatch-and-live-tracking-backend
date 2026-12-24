-- Adds one outlet, its fleet and its first staff account.
--
-- Usage (the password is read from the environment, so it stays out of the command):
--   STAFF_PASSWORD=... psql "$DATABASE" -v outlet='Corner Kitchen' -v lat=12.97 -v lng=77.59 \
--       -v email=staff@example.com -v staff='Asha' -f scripts/add-outlet.sql
\set ON_ERROR_STOP on
\getenv password STAFF_PASSWORD
\if :{?password}
\else
  \warn 'Set STAFF_PASSWORD first.'
  DO $$ BEGIN RAISE EXCEPTION 'STAFF_PASSWORD is not set'; END $$;
\endif

BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

SELECT length(:'password') < 8 AS too_short \gset
\if :too_short
  DO $$ BEGIN RAISE EXCEPTION 'STAFF_PASSWORD needs at least 8 characters'; END $$;
\endif

WITH fleet AS (
    INSERT INTO fleets (id) VALUES (gen_random_uuid()) RETURNING id
), outlet AS (
    INSERT INTO outlets (id, fleet_id, name, location)
    SELECT gen_random_uuid(), id, :'outlet', ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography FROM fleet
    RETURNING id
)
INSERT INTO users (id, role, email, password_hash, name, outlet_id)
SELECT gen_random_uuid(), 'OUTLET_STAFF', lower(:'email'), crypt(:'password', gen_salt('bf', 10)), :'staff', id FROM outlet
RETURNING outlet_id;
COMMIT;
