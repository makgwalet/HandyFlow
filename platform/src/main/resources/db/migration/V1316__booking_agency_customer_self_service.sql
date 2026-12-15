-- Booking Agency: a customer can move or cancel their own booking from a private link in their email (BA-25).
-- manage_token is the key in that link. It is made the first time an email with the link goes out, so old bookings get one with their next reminder.
-- customer_self_service is a per-client switch: false = no link in this client's customer emails and the link page answers "not found".
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS manage_token varchar(32);
CREATE UNIQUE INDEX IF NOT EXISTS uq_booka_bookings_manage_token ON booka_bookings (manage_token) WHERE manage_token IS NOT NULL;
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS customer_self_service boolean NOT NULL DEFAULT true;
