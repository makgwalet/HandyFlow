-- Bookings: rooms (chairs, bays, treatment rooms) that a booking can need besides a person.
-- A service with no rooms ticked behaves exactly as before. A service with rooms ticked needs one of them to be free.

CREATE TABLE IF NOT EXISTS booking_rooms (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants(id),
    name        VARCHAR(100) NOT NULL,
    active      BOOLEAN NOT NULL DEFAULT true,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

-- One name once per business (capitals ignored), so the day view is never confusing.
CREATE UNIQUE INDEX IF NOT EXISTS ux_booking_rooms_name ON booking_rooms (tenant_id, lower(name));

CREATE TABLE IF NOT EXISTS booking_service_rooms (
    service_id UUID NOT NULL REFERENCES booking_services(id) ON DELETE CASCADE,
    room_id    UUID NOT NULL REFERENCES booking_rooms(id)    ON DELETE CASCADE,
    PRIMARY KEY (service_id, room_id)
);

ALTER TABLE bookings ADD COLUMN IF NOT EXISTS room_id UUID REFERENCES booking_rooms(id);
CREATE INDEX IF NOT EXISTS ix_bookings_room_date ON bookings (room_id, booking_date) WHERE room_id IS NOT NULL;

-- The same "no two active bookings may overlap" rule as for people (V1301), now for a room. Buffers count (cleaning time).
DO $$
BEGIN
    ALTER TABLE bookings ADD CONSTRAINT bookings_room_no_overlap
        EXCLUDE USING gist (room_id WITH =, slot WITH &&)
        WHERE (room_id IS NOT NULL AND status NOT IN ('CANCELLED', 'NO_SHOW'));
EXCEPTION
    WHEN duplicate_object OR duplicate_table THEN NULL;
END $$;
