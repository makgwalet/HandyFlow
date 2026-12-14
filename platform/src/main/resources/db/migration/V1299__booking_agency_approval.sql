-- Booking Agency approval: a client can ask to approve each booking made for its customers (status PENDING) before it is confirmed.
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS requires_approval boolean NOT NULL DEFAULT false;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS decided_at timestamptz;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS decided_by_name varchar(200);

-- Waiting bookings, for the portal's "waiting for you" count and list.
CREATE INDEX IF NOT EXISTS idx_booka_bookings_pending ON booka_bookings (client_id, start_datetime) WHERE status = 'PENDING';
