-- Bookings: a real "no two active bookings of one person may overlap" rule, buffers included.
-- The old index (V97) only stopped two bookings with the identical start AND end time.

-- The buffers a booking needs are kept on the booking itself, from the service at the time it was made.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS buffer_before_minutes integer NOT NULL DEFAULT 0;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS buffer_after_minutes  integer NOT NULL DEFAULT 0;

-- Existing bookings get the buffers their service has now (best available for history).
UPDATE bookings b
   SET buffer_before_minutes = s.buffer_before_minutes,
       buffer_after_minutes  = s.buffer_after_minutes
  FROM booking_services s
 WHERE s.id = b.service_id
   AND b.buffer_before_minutes = 0 AND b.buffer_after_minutes = 0
   AND (s.buffer_before_minutes <> 0 OR s.buffer_after_minutes <> 0);

-- The time a booking keeps clear. A booking that runs past midnight (old data) is held to the end of its day.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS slot tsrange GENERATED ALWAYS AS (
    tsrange(
        (booking_date + start_time) - make_interval(mins => buffer_before_minutes),
        (CASE WHEN end_time > start_time THEN booking_date + end_time ELSE booking_date + interval '1 day' END)
            + make_interval(mins => buffer_after_minutes),
        '[)')
) STORED;

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- If the existing data already has overlapping bookings, the constraint cannot be added. Then we say so in the log and carry on:
-- the application checks the same rule under a lock. Fix the listed bookings by hand and add the constraint afterwards.
DO $$
BEGIN
    ALTER TABLE bookings ADD CONSTRAINT bookings_no_overlap
        EXCLUDE USING gist (staff_id WITH =, slot WITH &&)
        WHERE (staff_id IS NOT NULL AND status NOT IN ('CANCELLED', 'NO_SHOW'));
EXCEPTION
    WHEN duplicate_object OR duplicate_table THEN NULL;
    WHEN exclusion_violation THEN
        RAISE WARNING 'bookings_no_overlap was NOT added: existing active bookings overlap. Find them with: SELECT a.booking_number, b.booking_number FROM bookings a JOIN bookings b ON a.staff_id = b.staff_id AND a.id < b.id AND a.slot && b.slot WHERE a.status NOT IN (''CANCELLED'',''NO_SHOW'') AND b.status NOT IN (''CANCELLED'',''NO_SHOW'');';
END $$;
