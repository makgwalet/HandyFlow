-- Trips worked out from tracker data (audit E7). A suggestion is not a logbook entry: the office confirms it as Business, Private or Commute, or dismisses it.
ALTER TABLE fleet_telematics_settings ADD COLUMN IF NOT EXISTS suggest_trips BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE fleet_trip_suggestions (
    id              UUID PRIMARY KEY,
    tenant_id       UUID             NOT NULL,
    vehicle_id      UUID             NOT NULL REFERENCES fleet_vehicles (id),
    driver_id       UUID,
    start_at        TIMESTAMPTZ      NOT NULL,
    end_at          TIMESTAMPTZ      NOT NULL,
    start_latitude  DOUBLE PRECISION NOT NULL,
    start_longitude DOUBLE PRECISION NOT NULL,
    end_latitude    DOUBLE PRECISION NOT NULL,
    end_longitude   DOUBLE PRECISION NOT NULL,
    start_odometer  INTEGER          NOT NULL,
    end_odometer    INTEGER          NOT NULL,
    distance_km     INTEGER          NOT NULL,
    status          VARCHAR(20)      NOT NULL DEFAULT 'PENDING',
    trip_id         UUID,
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ      NOT NULL,
    CONSTRAINT uq_fleet_trip_suggestion UNIQUE (vehicle_id, start_at)
);
CREATE INDEX idx_fleet_trip_suggestions_status ON fleet_trip_suggestions (tenant_id, status, start_at DESC);
