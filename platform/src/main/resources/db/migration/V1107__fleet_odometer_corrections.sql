-- FLEET-06: a vehicle's odometer can only count up, so one typo locked it for good. A correction is now possible, by an administrator,
-- with a reason, and every one is kept here (old value, new value, who, when, why).
CREATE TABLE fleet_odometer_corrections (
    id                UUID PRIMARY KEY,
    tenant_id         UUID         NOT NULL,
    vehicle_id        UUID         NOT NULL REFERENCES fleet_vehicles (id),
    previous_odometer INTEGER      NOT NULL,
    corrected_odometer INTEGER     NOT NULL,
    reason            VARCHAR(1000) NOT NULL,
    corrected_by      UUID,
    corrected_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_fleet_odometer_corrections_vehicle ON fleet_odometer_corrections (tenant_id, vehicle_id, corrected_at DESC);
