-- Meters, readings, tariffs and utility billing (PR-27). Utility charges land on the lease as type UTILITIES.
CREATE TABLE IF NOT EXISTS property_meters (
    id           UUID PRIMARY KEY,
    tenant_id    UUID         NOT NULL,
    property_id  UUID         NOT NULL REFERENCES properties(id),
    unit_id      UUID REFERENCES property_units(id),          -- empty = the building's own (bulk) meter
    kind         VARCHAR(12)  NOT NULL CHECK (kind IN ('ELECTRICITY', 'WATER', 'GAS')),
    meter_number VARCHAR(40)  NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_property_meter_number ON property_meters (tenant_id, kind, lower(meter_number));
CREATE INDEX IF NOT EXISTS idx_property_meters_prop ON property_meters (property_id, kind);

CREATE TABLE IF NOT EXISTS property_meter_readings (
    id           UUID PRIMARY KEY,
    tenant_id    UUID         NOT NULL,
    meter_id     UUID         NOT NULL REFERENCES property_meters(id),
    reading_date DATE         NOT NULL,
    reading      NUMERIC(14,3) NOT NULL CHECK (reading >= 0),
    note         VARCHAR(200),
    entered_by   UUID,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (meter_id, reading_date)
);

-- What one unit of a utility costs at a property, plus a fixed monthly charge. The latest row on or before the period applies.
CREATE TABLE IF NOT EXISTS property_utility_tariffs (
    tenant_id      UUID          NOT NULL,
    property_id    UUID          NOT NULL REFERENCES properties(id),
    kind           VARCHAR(12)   NOT NULL CHECK (kind IN ('ELECTRICITY', 'WATER', 'GAS')),
    effective_from DATE          NOT NULL,
    rate_per_unit  NUMERIC(12,4) NOT NULL CHECK (rate_per_unit >= 0),
    basic_charge   NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (basic_charge >= 0),
    PRIMARY KEY (property_id, kind, effective_from)
);

-- One bill per unit, utility and month, so billing twice cannot charge twice.
CREATE TABLE IF NOT EXISTS property_utility_bills (
    id           UUID PRIMARY KEY,
    tenant_id    UUID          NOT NULL,
    property_id  UUID          NOT NULL REFERENCES properties(id),
    unit_id      UUID          NOT NULL REFERENCES property_units(id),
    lease_id     UUID          NOT NULL REFERENCES leases(id),
    kind         VARCHAR(12)   NOT NULL,
    period_year  INT           NOT NULL,
    period_month INT           NOT NULL CHECK (period_month BETWEEN 1 AND 12),
    method       VARCHAR(10)   NOT NULL CHECK (method IN ('TARIFF', 'APPORTION')),
    consumption  NUMERIC(14,3),
    amount_excl  NUMERIC(14,2) NOT NULL CHECK (amount_excl > 0),
    tx_id        UUID,
    created_by   UUID,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (property_id, unit_id, kind, period_year, period_month)
);
