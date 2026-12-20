-- POS-5: an optional nightly email to the owner with the day's takings. Off until an administrator turns it on and gives an address.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS daily_summary_on    BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS daily_summary_email VARCHAR(254);
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS daily_summary_last_sent DATE;
