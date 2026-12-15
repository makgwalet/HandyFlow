-- Lets a business keep some services off the public booking page (staff can still book them).
-- Existing services stay online-bookable, so nothing changes until someone switches one off.
ALTER TABLE booking_services ADD COLUMN IF NOT EXISTS bookable_online BOOLEAN NOT NULL DEFAULT TRUE;
