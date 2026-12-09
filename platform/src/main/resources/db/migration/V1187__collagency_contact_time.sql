-- Collections Agency: optional time of day for a logged contact, so the contact-hours rule can judge it.
-- Nullable: existing rows and callers that send only a date are unchanged.
ALTER TABLE collagency_contact_logs ADD COLUMN IF NOT EXISTS contact_time TIME;
