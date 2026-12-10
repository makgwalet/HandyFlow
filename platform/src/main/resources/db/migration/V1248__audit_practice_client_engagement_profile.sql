-- Audit Practice: facts about a client and an engagement that other rules read later
-- (public-interest or listed entity, reporting framework, year-end, first year, previous auditor).
-- Separate tables, so nothing existing changes. A row appears only once the firm saves a profile. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_client_profile (
    client_id           UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    public_interest     BOOLEAN NOT NULL DEFAULT FALSE,
    reporting_framework VARCHAR(20),
    year_end_month      SMALLINT,
    year_end_day        SMALLINT,
    first_audit_year    INTEGER,
    previous_auditor    VARCHAR(200),
    tax_no              VARCHAR(40),
    vat_no              VARCHAR(40),
    address             VARCHAR(500),
    updated_by          UUID,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ap_client_profile_framework CHECK (reporting_framework IS NULL OR reporting_framework IN ('IFRS', 'IFRS_SME', 'GRAP', 'OTHER')),
    CONSTRAINT ap_client_profile_month CHECK (year_end_month IS NULL OR year_end_month BETWEEN 1 AND 12),
    CONSTRAINT ap_client_profile_day CHECK (year_end_day IS NULL OR year_end_day BETWEEN 1 AND 31),
    CONSTRAINT ap_client_profile_both CHECK ((year_end_month IS NULL) = (year_end_day IS NULL))
);
CREATE INDEX IF NOT EXISTS idx_ap_client_profile_tenant ON ap_client_profile (tenant_id);

-- NULL framework or public_interest on the engagement means "as the client".
CREATE TABLE IF NOT EXISTS ap_engagement_profile (
    engagement_id       UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    public_interest     BOOLEAN,
    reporting_framework VARCHAR(20),
    first_year          BOOLEAN NOT NULL DEFAULT FALSE,
    note                VARCHAR(500),
    updated_by          UUID,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ap_engagement_profile_framework CHECK (reporting_framework IS NULL OR reporting_framework IN ('IFRS', 'IFRS_SME', 'GRAP', 'OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ap_engagement_profile_tenant ON ap_engagement_profile (tenant_id);
