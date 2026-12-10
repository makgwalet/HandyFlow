-- Audit Practice: joint audit engagements. A record of the arrangement kept on the engagement: the firms, the division of work,
-- cross-reviews and differences of opinion. The other firms are described by name; they are not linked to other tenants. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_joint_audits (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id            UUID NOT NULL,
    engagement_id        UUID NOT NULL UNIQUE REFERENCES ap_engagements (id),
    agreement_on         DATE,
    agreement_ref        VARCHAR(300),
    dispute_process      TEXT,
    archive_confirmed_on DATE,
    created_by           UUID NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_joint_audits ON ap_joint_audits (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_joint_firms (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id            UUID NOT NULL,
    joint_id             UUID NOT NULL REFERENCES ap_joint_audits (id),
    firm_name            VARCHAR(200) NOT NULL,
    is_own               BOOLEAN NOT NULL DEFAULT FALSE,
    partner_name         VARCHAR(200),
    independence_on      DATE,
    quality_checked_on   DATE,
    quality_note         TEXT,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_joint_firm_name CHECK (btrim(firm_name) <> '')
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_joint_firm_name ON ap_joint_firms (joint_id, lower(firm_name));
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_joint_firm_own ON ap_joint_firms (joint_id) WHERE is_own;

CREATE TABLE IF NOT EXISTS ap_joint_allocations (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id             UUID NOT NULL,
    joint_id              UUID NOT NULL REFERENCES ap_joint_audits (id),
    area                  VARCHAR(300) NOT NULL,
    basis                 VARCHAR(20) NOT NULL CHECK (basis IN ('BUSINESS_UNIT', 'LOCATION', 'ACCOUNT', 'OTHER')),
    firm_id               UUID REFERENCES ap_joint_firms (id),   -- NULL means done jointly
    agreed_on             DATE,
    told_governance_on    DATE,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_joint_area CHECK (btrim(area) <> '')
);
CREATE INDEX IF NOT EXISTS ix_ap_joint_alloc ON ap_joint_allocations (tenant_id, joint_id);

CREATE TABLE IF NOT EXISTS ap_joint_crossreviews (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    joint_id         UUID NOT NULL REFERENCES ap_joint_audits (id),
    stage            VARCHAR(10) NOT NULL CHECK (stage IN ('PLANNING', 'EXECUTION', 'COMPLETION')),
    firm_id          UUID NOT NULL REFERENCES ap_joint_firms (id),   -- whose work was reviewed
    method           VARCHAR(20) NOT NULL CHECK (method IN ('WORKING_PAPER_REVIEW', 'INQUIRY_ONLY')),
    items_reviewed   TEXT NOT NULL,
    reviewer_name    VARCHAR(200) NOT NULL,
    reviewed_on      DATE NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_joint_cr_items CHECK (btrim(items_reviewed) <> '' AND btrim(reviewer_name) <> '')
);
CREATE INDEX IF NOT EXISTS ix_ap_joint_cr ON ap_joint_crossreviews (tenant_id, joint_id);

CREATE TABLE IF NOT EXISTS ap_joint_differences (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    joint_id     UUID NOT NULL REFERENCES ap_joint_audits (id),
    topic        VARCHAR(300) NOT NULL,
    detail       TEXT,
    raised_on    DATE NOT NULL,
    status       VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED', 'UNRESOLVED')),
    resolution   TEXT,
    resolved_on  DATE,
    created_by   UUID NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_joint_diff_topic CHECK (btrim(topic) <> ''),
    CONSTRAINT ck_ap_joint_diff_resolved CHECK (status = 'OPEN' OR (resolution IS NOT NULL AND btrim(resolution) <> '' AND resolved_on IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS ix_ap_joint_diff ON ap_joint_differences (tenant_id, joint_id);
