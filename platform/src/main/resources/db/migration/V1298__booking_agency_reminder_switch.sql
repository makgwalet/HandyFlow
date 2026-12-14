-- Booking Agency: a client business can ask for its customers not to be sent booking reminders.
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS customer_reminders boolean NOT NULL DEFAULT true;
