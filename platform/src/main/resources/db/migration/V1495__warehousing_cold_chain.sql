-- Warehousing: cold-chain readings. A location may have optional temperature limits; staff type in readings; a reading outside the limits is an
-- EXCURSION that shows on a list until someone acknowledges it with a note. Nothing is moved or blocked automatically, and nothing existing changes.
-- Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_location_temp_limits (
    tenant_id    UUID         NOT NULL,
    location_id  UUID         NOT NULL REFERENCES whse_locations (id),
    min_c        NUMERIC(4,1),
    max_c        NUMERIC(4,1),
    updated_by   UUID,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (location_id),
    CONSTRAINT chk_whse_temp_limit_one CHECK (min_c IS NOT NULL OR max_c IS NOT NULL),
    CONSTRAINT chk_whse_temp_limit_order CHECK (min_c IS NULL OR max_c IS NULL OR min_c < max_c),
    CONSTRAINT chk_whse_temp_limit_range CHECK ((min_c IS NULL OR min_c BETWEEN -80 AND 60) AND (max_c IS NULL OR max_c BETWEEN -80 AND 60))
);

-- A reading keeps a copy of the limits that applied when it was typed, so changing the limits later does not rewrite history.
CREATE TABLE IF NOT EXISTS whse_temperature_readings (
    id            UUID PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    location_id   UUID         NOT NULL REFERENCES whse_locations (id),
    reading_c     NUMERIC(4,1) NOT NULL,
    read_at       TIMESTAMPTZ  NOT NULL,
    note          VARCHAR(300),
    min_c         NUMERIC(4,1),
    max_c         NUMERIC(4,1),
    result        VARCHAR(10)  NOT NULL,
    recorded_by   UUID,
    recorded_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ack_by        UUID,
    ack_at        TIMESTAMPTZ,
    ack_note      VARCHAR(300),
    CONSTRAINT chk_whse_reading_range CHECK (reading_c BETWEEN -80 AND 60),
    CONSTRAINT chk_whse_reading_result CHECK (result IN ('OK', 'UNCHECKED', 'LOW', 'HIGH')),
    CONSTRAINT chk_whse_reading_ack CHECK ((ack_at IS NULL AND ack_by IS NULL AND ack_note IS NULL)
                                        OR (result IN ('LOW', 'HIGH') AND ack_at IS NOT NULL AND ack_note IS NOT NULL AND length(btrim(ack_note)) >= 5))
);
CREATE INDEX IF NOT EXISTS idx_whse_readings_location ON whse_temperature_readings (tenant_id, location_id, read_at DESC);
CREATE INDEX IF NOT EXISTS idx_whse_readings_open ON whse_temperature_readings (tenant_id, read_at DESC) WHERE result IN ('LOW', 'HIGH') AND ack_at IS NULL;

-- A reading is a record: it is never deleted, and only the acknowledgement may be filled in (once).
CREATE OR REPLACE FUNCTION whse_reading_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A temperature reading cannot be deleted';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.location_id IS DISTINCT FROM OLD.location_id
       OR NEW.reading_c IS DISTINCT FROM OLD.reading_c OR NEW.read_at IS DISTINCT FROM OLD.read_at OR NEW.note IS DISTINCT FROM OLD.note
       OR NEW.min_c IS DISTINCT FROM OLD.min_c OR NEW.max_c IS DISTINCT FROM OLD.max_c OR NEW.result IS DISTINCT FROM OLD.result
       OR NEW.recorded_by IS DISTINCT FROM OLD.recorded_by OR NEW.recorded_at IS DISTINCT FROM OLD.recorded_at THEN
        RAISE EXCEPTION 'A temperature reading cannot be changed';
    END IF;
    IF OLD.ack_at IS NOT NULL THEN
        RAISE EXCEPTION 'This reading has already been acknowledged';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_whse_reading_guard ON whse_temperature_readings;
CREATE TRIGGER trg_whse_reading_guard BEFORE UPDATE OR DELETE ON whse_temperature_readings FOR EACH ROW EXECUTE FUNCTION whse_reading_guard();
