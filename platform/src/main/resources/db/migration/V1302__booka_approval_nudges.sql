-- Booking Agency: a client who has not answered an approval request is nudged (once a day-ish, at most twice).
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS approval_nudge_count integer NOT NULL DEFAULT 0;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS approval_nudged_at timestamptz;
