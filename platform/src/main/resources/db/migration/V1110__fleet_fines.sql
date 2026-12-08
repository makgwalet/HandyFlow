-- FLEET-22: traffic fines and AARTO infringement notices. Capture the notice, find who was driving, nominate the driver, track payment and recovery.
CREATE TABLE fleet_fines (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID           NOT NULL,
    vehicle_id           UUID           NOT NULL REFERENCES fleet_vehicles (id),
    registration         VARCHAR(30)    NOT NULL,
    driver_id            UUID,
    driver_name          VARCHAR(200),
    driver_source        VARCHAR(20)    NOT NULL DEFAULT 'NONE',
    notice_number        VARCHAR(60)    NOT NULL,
    authority            VARCHAR(150),
    aarto                BOOLEAN        NOT NULL DEFAULT TRUE,
    offence              VARCHAR(500)   NOT NULL,
    offence_at           TIMESTAMPTZ    NOT NULL,
    location             VARCHAR(255),
    penalty_amount       NUMERIC(12, 2) NOT NULL,
    discounted_amount    NUMERIC(12, 2),
    additional_fees      NUMERIC(12, 2) NOT NULL DEFAULT 0,
    served_on            DATE           NOT NULL,
    stage                VARCHAR(30)    NOT NULL DEFAULT 'INFRINGEMENT_NOTICE',
    stage_changed_on     DATE,
    status               VARCHAR(20)    NOT NULL DEFAULT 'OPEN',
    nominated_driver_id  UUID,
    nominated_name       VARCHAR(200),
    nominated_on         DATE,
    nomination_reference VARCHAR(100),
    paid_on              DATE,
    paid_amount          NUMERIC(12, 2),
    cancelled_reason     VARCHAR(500),
    recover_from_driver  BOOLEAN        NOT NULL DEFAULT FALSE,
    recovered_amount     NUMERIC(12, 2),
    recovered_on         DATE,
    notes                VARCHAR(1000),
    created_by           UUID,
    created_at           TIMESTAMPTZ    NOT NULL,
    updated_at           TIMESTAMPTZ    NOT NULL,
    version              BIGINT         NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_fleet_fines_notice ON fleet_fines (tenant_id, notice_number);
CREATE INDEX idx_fleet_fines_vehicle ON fleet_fines (tenant_id, vehicle_id, offence_at DESC);
CREATE INDEX idx_fleet_fines_driver ON fleet_fines (tenant_id, driver_id);
CREATE INDEX idx_fleet_fines_open ON fleet_fines (status) WHERE status IN ('OPEN', 'REPRESENTATION');
