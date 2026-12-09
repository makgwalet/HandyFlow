-- Bookkeeping work queue: the day of the following month by which a month's books are due to be closed. Re-runnable.
ALTER TABLE bk_settings ADD COLUMN IF NOT EXISTS close_due_day INT NOT NULL DEFAULT 10;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'bk_settings_close_due_day_chk') THEN
        ALTER TABLE bk_settings ADD CONSTRAINT bk_settings_close_due_day_chk CHECK (close_due_day BETWEEN 1 AND 28);
    END IF;
END $$;
