-- Adds the test logins from the README: one outlet with staff, a rider and a customer.
-- The password is public, so use this for a demo only. Running it again changes nothing.
--
-- Usage: psql "$DATABASE" -f scripts/add-demo.sql
\set ON_ERROR_STOP on
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO fleets (id) VALUES ('00000000-0000-4000-8000-000000000001') ON CONFLICT DO NOTHING;
INSERT INTO outlets (id, fleet_id, name, location)
VALUES ('00000000-0000-4000-8000-000000000002', '00000000-0000-4000-8000-000000000001', 'Demo Kitchen',
        ST_SetSRID(ST_MakePoint(77.5946, 12.9716), 4326)::geography)
ON CONFLICT DO NOTHING;
INSERT INTO users (id, role, email, password_hash, name, outlet_id) VALUES
    ('00000000-0000-4000-8000-000000000003', 'OUTLET_STAFF', 'staff@demo.example',
     crypt('tomato-demo', gen_salt('bf', 10)), 'Demo Staff', '00000000-0000-4000-8000-000000000002'),
    ('00000000-0000-4000-8000-000000000004', 'RIDER', 'rider@demo.example',
     crypt('tomato-demo', gen_salt('bf', 10)), 'Demo Rider', NULL),
    ('00000000-0000-4000-8000-000000000005', 'CUSTOMER', 'customer@demo.example',
     crypt('tomato-demo', gen_salt('bf', 10)), 'Demo Customer', NULL)
ON CONFLICT DO NOTHING;
INSERT INTO riders (id, fleet_id, outlet_id, approval_status, capacity)
VALUES ('00000000-0000-4000-8000-000000000004', '00000000-0000-4000-8000-000000000001',
        '00000000-0000-4000-8000-000000000002', 'APPROVED', 2)
ON CONFLICT DO NOTHING;
COMMIT;
