-- Odometer sync from trackers (audit E7). Off until a tenant switches it on: a tracker's own odometer is not always the dashboard's.
ALTER TABLE fleet_telematics_settings ADD COLUMN IF NOT EXISTS sync_odometer BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE fleet_telematics_settings ADD COLUMN IF NOT EXISTS odometer_max_jump_km INTEGER NOT NULL DEFAULT 2000;
