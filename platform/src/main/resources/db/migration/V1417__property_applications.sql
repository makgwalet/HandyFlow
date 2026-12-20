-- Listings, applications and screening with consent (PR-28).
CREATE TABLE IF NOT EXISTS property_listings (
    id             UUID PRIMARY KEY,
    tenant_id      UUID          NOT NULL,
    unit_id        UUID          NOT NULL REFERENCES property_units(id),
    title          VARCHAR(150)  NOT NULL,
    description    VARCHAR(2000),
    monthly_rent   NUMERIC(14,2) NOT NULL CHECK (monthly_rent > 0),
    available_from DATE,
    status         VARCHAR(10)   NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'CLOSED')),
    token          VARCHAR(40)   NOT NULL UNIQUE,         -- the public apply link
    created_by     UUID,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
-- One live listing per unit.
CREATE UNIQUE INDEX IF NOT EXISTS uq_listing_live ON property_listings (unit_id) WHERE status <> 'CLOSED';

CREATE TABLE IF NOT EXISTS property_applications (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    listing_id       UUID          NOT NULL REFERENCES property_listings(id),
    unit_id          UUID          NOT NULL REFERENCES property_units(id),
    applicant_name   VARCHAR(150)  NOT NULL,
    email            VARCHAR(200)  NOT NULL,
    phone            VARCHAR(30),
    id_number        TEXT,                                  -- encrypted
    employer         VARCHAR(150),
    monthly_income   NUMERIC(14,2) CHECK (monthly_income IS NULL OR monthly_income >= 0),
    status           VARCHAR(10)   NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'SCREENING', 'APPROVED', 'DECLINED', 'WITHDRAWN', 'CONVERTED')),
    consent_at       TIMESTAMPTZ,                           -- the applicant agreed to a credit and reference check
    consent_text     VARCHAR(600),
    lease_id         UUID,
    decision_note    VARCHAR(500),
    decided_by       UUID,
    decided_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_applications_listing ON property_applications (tenant_id, listing_id, status);

CREATE TABLE IF NOT EXISTS property_application_checks (
    id             UUID PRIMARY KEY,
    tenant_id      UUID         NOT NULL,
    application_id UUID         NOT NULL REFERENCES property_applications(id),
    provider       VARCHAR(40)  NOT NULL,
    kind           VARCHAR(12)  NOT NULL CHECK (kind IN ('CREDIT', 'REFERENCE', 'AFFORDABILITY')),
    score          INT CHECK (score IS NULL OR score BETWEEN 0 AND 1000),
    outcome        VARCHAR(8)   NOT NULL CHECK (outcome IN ('PASS', 'REVIEW', 'FAIL')),
    report_ref     VARCHAR(200),
    note           VARCHAR(500),
    run_by         UUID,
    run_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_app_checks_app ON property_application_checks (application_id, run_at DESC);
