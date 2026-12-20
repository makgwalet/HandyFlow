-- CPI and stepped escalations (PR-24). Existing leases stay FIXED, so nothing changes for them.
ALTER TABLE leases ADD COLUMN IF NOT EXISTS escalation_kind VARCHAR(8) NOT NULL DEFAULT 'FIXED';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_leases_escalation_kind') THEN
        ALTER TABLE leases ADD CONSTRAINT chk_leases_escalation_kind CHECK (escalation_kind IN ('FIXED', 'CPI', 'STEPPED'));
    END IF;
END $$;

-- Stepped: the increase for each anniversary (1 = first anniversary).
CREATE TABLE IF NOT EXISTS lease_escalation_steps (
    lease_id        UUID          NOT NULL REFERENCES leases(id),
    tenant_id       UUID          NOT NULL,
    anniversary_no  INT           NOT NULL CHECK (anniversary_no BETWEEN 1 AND 60),
    percent         NUMERIC(6,2)  NOT NULL CHECK (percent >= 0 AND percent <= 100),
    PRIMARY KEY (lease_id, anniversary_no)
);

-- CPI: the figure the business uses for increases that take effect in a calendar year (for example the latest annual CPI).
-- Until a figure is entered for a year, CPI leases with an anniversary in that year wait and are not changed.
CREATE TABLE IF NOT EXISTS property_cpi_rates (
    tenant_id       UUID          NOT NULL,
    effective_year  INT           NOT NULL CHECK (effective_year BETWEEN 2000 AND 2200),
    percent         NUMERIC(6,2)  NOT NULL CHECK (percent >= 0 AND percent <= 100),
    note            VARCHAR(200),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by      UUID,
    PRIMARY KEY (tenant_id, effective_year)
);
-- CPI leases may also add a fixed amount on top of CPI (CPI + 1%) and a cap.
ALTER TABLE leases ADD COLUMN IF NOT EXISTS cpi_margin NUMERIC(6,2) NOT NULL DEFAULT 0;
ALTER TABLE leases ADD COLUMN IF NOT EXISTS cpi_cap    NUMERIC(6,2);

-- Hand-over of an arrears lease to a collector or attorney (PR-24). A record of who, when and how much, with a pack of what was already sent.
-- It does not open a case in the Debt Collection module (cases there are built on invoices, not lease charges).
CREATE TABLE IF NOT EXISTS lease_collection_handovers (
    id             UUID PRIMARY KEY,
    tenant_id      UUID          NOT NULL,
    lease_id       UUID          NOT NULL REFERENCES leases(id),
    status         VARCHAR(10)   NOT NULL DEFAULT 'HANDED' CHECK (status IN ('HANDED', 'WITHDRAWN', 'SETTLED')),
    handed_to      VARCHAR(200)  NOT NULL,
    reference      VARCHAR(100),
    amount_owing   NUMERIC(14,2) NOT NULL,
    note           VARCHAR(500),
    handed_by      UUID,
    handed_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    closed_at      TIMESTAMPTZ,
    closed_note    VARCHAR(300)
);
-- One open hand-over per lease.
CREATE UNIQUE INDEX IF NOT EXISTS uq_lease_handover_open ON lease_collection_handovers (lease_id) WHERE status = 'HANDED';
