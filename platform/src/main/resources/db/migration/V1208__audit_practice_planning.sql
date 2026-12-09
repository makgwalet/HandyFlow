-- Audit Practice: materiality (a new row per revision) and the risk register of an engagement, with a history of every rating change.
-- Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_materiality (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    engagement_id    UUID NOT NULL REFERENCES ap_engagements (id),
    version          INT NOT NULL,
    benchmark        VARCHAR(20) NOT NULL CHECK (benchmark IN ('REVENUE', 'PROFIT_BEFORE_TAX', 'TOTAL_ASSETS', 'EQUITY', 'TOTAL_EXPENSES', 'OTHER')),
    benchmark_amount NUMERIC(16, 2) NOT NULL CHECK (benchmark_amount > 0),
    benchmark_pct    NUMERIC(7, 4) NOT NULL CHECK (benchmark_pct > 0 AND benchmark_pct <= 100),
    overall          NUMERIC(16, 2) NOT NULL,
    performance_pct  NUMERIC(7, 4) NOT NULL CHECK (performance_pct > 0 AND performance_pct <= 100),
    performance      NUMERIC(16, 2) NOT NULL,
    trivial_pct      NUMERIC(7, 4) NOT NULL CHECK (trivial_pct > 0 AND trivial_pct <= 100),
    trivial          NUMERIC(16, 2) NOT NULL,
    rationale        TEXT NOT NULL,
    set_by           UUID NOT NULL,
    set_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    approved_by      UUID,
    approved_at      TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_materiality_version ON ap_materiality (engagement_id, version);

-- A materiality version is a record: only its approval may be filled in, once.
CREATE OR REPLACE FUNCTION ap_materiality_is_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A materiality version cannot be deleted; record a new version'; END IF;
    IF OLD.approved_by IS NOT NULL OR
       (to_jsonb(NEW) - 'approved_by' - 'approved_at') IS DISTINCT FROM (to_jsonb(OLD) - 'approved_by' - 'approved_at') THEN
        RAISE EXCEPTION 'A materiality version cannot be changed; record a new version';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_materiality_fixed ON ap_materiality;
CREATE TRIGGER trg_ap_materiality_fixed BEFORE UPDATE OR DELETE ON ap_materiality
    FOR EACH ROW EXECUTE FUNCTION ap_materiality_is_fixed();

CREATE TABLE IF NOT EXISTS ap_risks (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL REFERENCES ap_engagements (id),
    area            VARCHAR(200) NOT NULL,
    assertion       VARCHAR(30) CHECK (assertion IS NULL OR assertion IN ('EXISTENCE', 'OCCURRENCE', 'COMPLETENESS', 'ACCURACY', 'VALUATION', 'RIGHTS_AND_OBLIGATIONS', 'CUT_OFF', 'CLASSIFICATION', 'PRESENTATION')),
    inherent_risk   VARCHAR(8) NOT NULL CHECK (inherent_risk IN ('LOW', 'MEDIUM', 'HIGH')),
    control_risk    VARCHAR(8) NOT NULL CHECK (control_risk IN ('LOW', 'MEDIUM', 'HIGH')),
    suggested_level VARCHAR(8) NOT NULL CHECK (suggested_level IN ('LOW', 'MEDIUM', 'HIGH')),
    final_level     VARCHAR(8) NOT NULL CHECK (final_level IN ('LOW', 'MEDIUM', 'HIGH')),
    override_reason TEXT,
    significant     BOOLEAN NOT NULL DEFAULT FALSE,
    fraud_risk      BOOLEAN NOT NULL DEFAULT FALSE,
    response        TEXT,
    created_by      UUID NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by      UUID NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- A rating that differs from the suggested one carries its reason.
    CONSTRAINT ck_ap_risk_override CHECK (final_level = suggested_level OR (override_reason IS NOT NULL AND btrim(override_reason) <> ''))
);
CREATE INDEX IF NOT EXISTS ix_ap_risks_engagement ON ap_risks (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_risk_history (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL,
    risk_id         UUID NOT NULL,
    action          VARCHAR(10) NOT NULL CHECK (action IN ('ADDED', 'CHANGED', 'REMOVED')),
    area            VARCHAR(200) NOT NULL,
    suggested_level VARCHAR(8) NOT NULL,
    final_level     VARCHAR(8) NOT NULL,
    override_reason TEXT,
    significant     BOOLEAN NOT NULL,
    fraud_risk      BOOLEAN NOT NULL,
    by_user         UUID NOT NULL,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_risk_history ON ap_risk_history (tenant_id, engagement_id, at);

CREATE OR REPLACE FUNCTION ap_risk_history_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The risk history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_risk_history_append_only ON ap_risk_history;
CREATE TRIGGER trg_ap_risk_history_append_only BEFORE UPDATE OR DELETE ON ap_risk_history
    FOR EACH ROW EXECUTE FUNCTION ap_risk_history_is_append_only();
