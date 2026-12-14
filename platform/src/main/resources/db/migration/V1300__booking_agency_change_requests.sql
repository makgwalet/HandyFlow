-- Booking Agency: a client can ask the agency to cancel or move a confirmed booking. The agency decides; nothing changes by itself.
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS change_request_type varchar(12);
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS change_request_note varchar(400);
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS change_requested_at timestamptz;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS change_requested_by varchar(200);

DO $$ BEGIN
    ALTER TABLE booka_bookings ADD CONSTRAINT ck_booka_bookings_change_type
        CHECK (change_request_type IS NULL OR change_request_type IN ('CANCEL', 'RESCHEDULE'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- Open requests, for the staff "asked to change" list.
CREATE INDEX IF NOT EXISTS idx_booka_bookings_change_request ON booka_bookings (client_id, start_datetime) WHERE change_request_type IS NOT NULL;
