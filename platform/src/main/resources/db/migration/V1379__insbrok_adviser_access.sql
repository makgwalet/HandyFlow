-- Insurance Brokerage: an adviser (owner) on each client, and an optional company switch that limits what non-admins see (audit BRK-12).
-- The switch is off by default, so nothing changes until an admin turns it on. Existing clients have no adviser until one is set.
ALTER TABLE insbrok_clients ADD COLUMN IF NOT EXISTS adviser_user_id UUID;
CREATE INDEX IF NOT EXISTS idx_insbrok_clients_adviser ON insbrok_clients (tenant_id, adviser_user_id);
ALTER TABLE insbrok_settings ADD COLUMN IF NOT EXISTS adviser_scope_on BOOLEAN NOT NULL DEFAULT FALSE;
