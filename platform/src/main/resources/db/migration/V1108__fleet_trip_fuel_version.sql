-- FLEET-20 (audit E8): optimistic locking on trips and fuel fill-ups, so two people editing or ending the same record cannot overwrite each other.
-- Existing rows start at version 0.
ALTER TABLE fleet_trips ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE fleet_fuel_fillups ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
