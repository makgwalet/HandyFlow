-- Contractors, quotes, approval limits and recharge for maintenance (PR-25).
CREATE TABLE IF NOT EXISTS property_contractors (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    name        VARCHAR(150) NOT NULL,
    trade       VARCHAR(60),
    email       VARCHAR(200),
    phone       VARCHAR(30),
    vat_number  VARCHAR(20),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_prop_contractors_tenant ON property_contractors (tenant_id, active);

-- What an owner has allowed to be spent on one job without a second person approving it (incl. VAT). Empty = every job needs the higher approval.
ALTER TABLE property_owners ADD COLUMN IF NOT EXISTS spend_limit NUMERIC(14,2) CHECK (spend_limit IS NULL OR spend_limit >= 0);

CREATE TABLE IF NOT EXISTS maintenance_jobs (
    id             UUID PRIMARY KEY,
    tenant_id      UUID          NOT NULL,
    request_id     UUID          NOT NULL REFERENCES maintenance_requests(id),
    contractor_id  UUID          NOT NULL REFERENCES property_contractors(id),
    status         VARCHAR(12)   NOT NULL DEFAULT 'QUOTING' CHECK (status IN ('QUOTING','QUOTED','APPROVED','COMPLETED','CANCELLED')),
    note           VARCHAR(500),
    quote_excl     NUMERIC(14,2) CHECK (quote_excl IS NULL OR quote_excl > 0),
    quote_vat      NUMERIC(14,2) CHECK (quote_vat IS NULL OR quote_vat >= 0),
    appointed_by   UUID,
    quoted_at      TIMESTAMPTZ,
    approved_by    UUID,
    approved_at    TIMESTAMPTZ,
    final_excl     NUMERIC(14,2) CHECK (final_excl IS NULL OR final_excl > 0),
    final_vat      NUMERIC(14,2) CHECK (final_vat IS NULL OR final_vat >= 0),
    invoice_ref    VARCHAR(60),
    completed_at   TIMESTAMPTZ,
    overrun_ok_by  UUID,
    recharge_to    VARCHAR(8) CHECK (recharge_to IS NULL OR recharge_to IN ('OWNER','TENANT')),
    recharged_at   TIMESTAMPTZ,
    recharge_ref   VARCHAR(100),
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_maint_jobs_request ON maintenance_jobs (request_id, created_at);
-- One live appointment per contractor per request, so a double click does not appoint twice.
CREATE UNIQUE INDEX IF NOT EXISTS uq_maint_jobs_live ON maintenance_jobs (request_id, contractor_id) WHERE status <> 'CANCELLED';
