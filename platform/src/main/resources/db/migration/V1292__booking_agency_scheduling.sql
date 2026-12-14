-- Booking agency scheduling: weekly opening hours per resource (with a break), closures (holidays, leave), the buffer kept apart from a
-- booking's end, and who made / cancelled / moved a booking and why. Booking times stay the client's own wall-clock time.

-- Weekly hours. A resource with any row here works only on the days it has a row for (1 = Monday ... 7 = Sunday).
-- A resource with no rows keeps using its single working_hours_start / working_hours_end on every day, as before.
CREATE TABLE booka_resource_hours (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    resource_id  UUID NOT NULL REFERENCES booka_resources(id) ON DELETE CASCADE,
    weekday      SMALLINT NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    open_time    TIME NOT NULL,
    close_time   TIME NOT NULL,
    break_start  TIME,
    break_end    TIME,
    CONSTRAINT uq_booka_resource_hours UNIQUE (resource_id, weekday),
    CONSTRAINT ck_booka_hours_order CHECK (open_time < close_time),
    CONSTRAINT ck_booka_break_order CHECK (break_start IS NULL OR break_end IS NULL OR
        (break_start < break_end AND break_start >= open_time AND break_end <= close_time))
);
CREATE INDEX idx_booka_resource_hours_tenant ON booka_resource_hours (tenant_id);

-- Closures: the whole client (resource_id null) or one resource, from date_from to date_to inclusive.
CREATE TABLE booka_closures (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    client_id    UUID NOT NULL REFERENCES booka_agency_clients(id),
    resource_id  UUID REFERENCES booka_resources(id) ON DELETE CASCADE,
    date_from    DATE NOT NULL,
    date_to      DATE NOT NULL,
    reason       VARCHAR(200),
    created_by   UUID,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_booka_closure_dates CHECK (date_from <= date_to)
);
CREATE INDEX idx_booka_closures_client ON booka_closures (client_id, date_from, date_to);

-- Bookings: the buffer is kept apart from the end time (older rows keep it inside end_datetime, buffer 0).
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS buffer_minutes INT NOT NULL DEFAULT 0;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS created_by UUID;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS cancel_reason VARCHAR(300);
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS cancelled_by UUID;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS rescheduled_count INT NOT NULL DEFAULT 0;
ALTER TABLE booka_bookings ADD COLUMN IF NOT EXISTS updated_by UUID;
CREATE INDEX IF NOT EXISTS idx_booka_bookings_client_start ON booka_bookings (client_id, start_datetime);
