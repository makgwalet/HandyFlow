-- Booking Agency reminders: remember what has already been sent, so nothing goes out twice.
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS reminder_sent_at timestamptz;
ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS last_reminder_at timestamptz;
ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS reminder_count integer NOT NULL DEFAULT 0;

-- Bookings from before this change that have already passed need no reminder.
UPDATE booka_bookings SET reminder_sent_at = now() WHERE reminder_sent_at IS NULL AND start_datetime < (now() AT TIME ZONE 'Africa/Johannesburg');

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_booka_invoices_reminder_count') THEN
        ALTER TABLE booka_invoices ADD CONSTRAINT chk_booka_invoices_reminder_count CHECK (reminder_count >= 0 AND reminder_count <= 10);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_booka_bookings_reminder_due ON booka_bookings (start_datetime) WHERE status = 'CONFIRMED' AND reminder_sent_at IS NULL;
