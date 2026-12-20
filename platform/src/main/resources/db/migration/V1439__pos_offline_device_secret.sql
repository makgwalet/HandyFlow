-- POS-7 (B12): each offline till can have a secret. Only a hash is kept; the secret itself is shown once when it is issued.
-- A till with no secret yet keeps working as before until an administrator issues one.
ALTER TABLE pos_offline_devices ADD COLUMN IF NOT EXISTS secret_hash      VARCHAR(64);
ALTER TABLE pos_offline_devices ADD COLUMN IF NOT EXISTS secret_issued_at TIMESTAMPTZ;
