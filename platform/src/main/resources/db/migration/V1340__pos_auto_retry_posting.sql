-- P4: optional automatic retry of failed or stuck shift journals. Off by default; the limit and spacing have no default.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS auto_retry_posting      BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS auto_retry_max_attempts INTEGER;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS auto_retry_gap_minutes  INTEGER;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_settings_auto_retry') THEN
        ALTER TABLE pos_settings ADD CONSTRAINT ck_pos_settings_auto_retry
            CHECK ((auto_retry_max_attempts IS NULL OR auto_retry_max_attempts > 0)
               AND (auto_retry_gap_minutes IS NULL OR auto_retry_gap_minutes > 0));
    END IF;
END $$;
