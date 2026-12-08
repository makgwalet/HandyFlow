-- FLEET-21: an issued SARS logbook is now kept exactly as it was handed over. Trips can be corrected later; the issued copy cannot change.
CREATE TABLE fleet_logbook_issues (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    vehicle_id       UUID          NOT NULL REFERENCES fleet_vehicles (id),
    driver_id        UUID,
    period_from      DATE          NOT NULL,
    period_to        DATE          NOT NULL,
    document_number  VARCHAR(60)   NOT NULL,
    storage_key      VARCHAR(500)  NOT NULL,
    file_name        VARCHAR(200)  NOT NULL,
    size_bytes       BIGINT        NOT NULL,
    sha256           VARCHAR(64)   NOT NULL,
    opening_odometer INTEGER,
    closing_odometer INTEGER,
    total_km         INTEGER       NOT NULL,
    business_km      INTEGER       NOT NULL,
    private_km       INTEGER       NOT NULL,
    trip_count       INTEGER       NOT NULL,
    issued_by        UUID,
    issued_at        TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_fleet_logbook_issues_vehicle ON fleet_logbook_issues (tenant_id, vehicle_id, issued_at DESC);
