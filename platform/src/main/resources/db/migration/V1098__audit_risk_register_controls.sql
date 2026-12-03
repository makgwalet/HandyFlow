-- V1098: a risk register and a control library for internal audit, with a mapping from risks to controls. Until now risk existed only as a
-- score on a universe entry. All three tables are new, so nothing existing changes. Re-runnable.

CREATE TABLE IF NOT EXISTS audit_risks (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id             UUID NOT NULL,
    universe_entry_id     UUID REFERENCES audit_universe_entries (id),
    title                 VARCHAR(200) NOT NULL,
    description           TEXT,
    category              VARCHAR(20) NOT NULL DEFAULT 'OPERATIONAL',
    owner_id              UUID,
    likelihood            SMALLINT NOT NULL,
    impact                SMALLINT NOT NULL,
    residual_likelihood   SMALLINT,
    residual_impact       SMALLINT,
    status                VARCHAR(10) NOT NULL DEFAULT 'OPEN',
    created_by            UUID,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_audit_risk_category CHECK (category IN ('STRATEGIC', 'OPERATIONAL', 'FINANCIAL', 'COMPLIANCE', 'TECHNOLOGY', 'FRAUD', 'REPUTATIONAL', 'OTHER')),
    CONSTRAINT chk_audit_risk_status CHECK (status IN ('OPEN', 'ACCEPTED', 'CLOSED')),
    CONSTRAINT chk_audit_risk_likelihood CHECK (likelihood BETWEEN 1 AND 5),
    CONSTRAINT chk_audit_risk_impact CHECK (impact BETWEEN 1 AND 5),
    CONSTRAINT chk_audit_risk_residual_l CHECK (residual_likelihood IS NULL OR residual_likelihood BETWEEN 1 AND 5),
    CONSTRAINT chk_audit_risk_residual_i CHECK (residual_impact IS NULL OR residual_impact BETWEEN 1 AND 5),
    CONSTRAINT chk_audit_risk_residual_pair CHECK ((residual_likelihood IS NULL) = (residual_impact IS NULL))
);
CREATE INDEX IF NOT EXISTS idx_audit_risks_tenant ON audit_risks (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_audit_risks_entry ON audit_risks (tenant_id, universe_entry_id);

CREATE TABLE IF NOT EXISTS audit_controls (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    title            VARCHAR(200) NOT NULL,
    description      TEXT,
    control_type     VARCHAR(12) NOT NULL DEFAULT 'PREVENTIVE',
    nature           VARCHAR(10) NOT NULL DEFAULT 'MANUAL',
    frequency        VARCHAR(12) NOT NULL DEFAULT 'MONTHLY',
    owner_id         UUID,
    status           VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    created_by       UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_audit_control_type CHECK (control_type IN ('PREVENTIVE', 'DETECTIVE', 'CORRECTIVE')),
    CONSTRAINT chk_audit_control_nature CHECK (nature IN ('MANUAL', 'AUTOMATED', 'HYBRID')),
    CONSTRAINT chk_audit_control_frequency CHECK (frequency IN ('CONTINUOUS', 'DAILY', 'WEEKLY', 'MONTHLY', 'QUARTERLY', 'ANNUALLY', 'AD_HOC')),
    CONSTRAINT chk_audit_control_status CHECK (status IN ('ACTIVE', 'RETIRED'))
);
CREATE INDEX IF NOT EXISTS idx_audit_controls_tenant ON audit_controls (tenant_id, status);

CREATE TABLE IF NOT EXISTS audit_risk_controls (
    risk_id      UUID NOT NULL REFERENCES audit_risks (id),
    control_id   UUID NOT NULL REFERENCES audit_controls (id),
    tenant_id    UUID NOT NULL,
    coverage     VARCHAR(8) NOT NULL DEFAULT 'FULL',
    linked_by    UUID,
    linked_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (risk_id, control_id),
    CONSTRAINT chk_audit_risk_control_coverage CHECK (coverage IN ('FULL', 'PARTIAL'))
);
CREATE INDEX IF NOT EXISTS idx_audit_risk_controls_control ON audit_risk_controls (tenant_id, control_id);
