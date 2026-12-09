-- Reminders to a client's portal users about requests still open. OFF until an administrator turns it on.
--   bk_settings.client_reminders      'OFF' (default) or 'ON'
--   bk_settings.reminder_after_days   first reminder after this many days open, then again after this many more (2 to 60, default 7)
--   bk_client_queries                 how many reminders a request has had and when the last went, so the daily sweep does not repeat itself
ALTER TABLE bk_settings ADD COLUMN IF NOT EXISTS client_reminders VARCHAR(3) NOT NULL DEFAULT 'OFF';
ALTER TABLE bk_settings ADD COLUMN IF NOT EXISTS reminder_after_days INT NOT NULL DEFAULT 7;
ALTER TABLE bk_client_queries ADD COLUMN IF NOT EXISTS reminders_sent INT NOT NULL DEFAULT 0;
ALTER TABLE bk_client_queries ADD COLUMN IF NOT EXISTS last_reminded_at TIMESTAMPTZ;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'bk_settings_client_reminders_chk') THEN
        ALTER TABLE bk_settings ADD CONSTRAINT bk_settings_client_reminders_chk CHECK (client_reminders IN ('ON', 'OFF'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'bk_settings_reminder_days_chk') THEN
        ALTER TABLE bk_settings ADD CONSTRAINT bk_settings_reminder_days_chk CHECK (reminder_after_days BETWEEN 2 AND 60);
    END IF;
END $$;
