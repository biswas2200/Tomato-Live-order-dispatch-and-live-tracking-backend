-- Baseline migration: enable the PostGIS extension used by rider locations.
-- Schema tables are added in later migrations (M1).
CREATE EXTENSION IF NOT EXISTS postgis;
