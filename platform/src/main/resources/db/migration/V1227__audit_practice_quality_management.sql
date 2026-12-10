-- Audit Practice: the firm's own quality management register. The firm writes its quality risks, the responses to them, records
-- monitoring checks, and tracks deficiencies to closure. The area names are labels only. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_qm_risks (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    seq         INT NOT NULL,
    area        VARCHAR(40) NOT NULL CHECK (area IN ('GOVERNANCE_AND_LEADERSHIP', 'ETHICAL_REQUIREMENTS', 'ACCEPTANCE_AND_CONTINUANCE', 'ENGAGEMENT_PERFORMANCE',
                                                    'RESOURCES', 'INFORMATION_AND_COMMUNICATION', 'MONITORING_AND_REMEDIATION', 'OTHER')),
    description TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    status      VARCHAR(8) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'RETIRED')),
    created_by  UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_qm_risk_seq UNIQUE (tenant_id, seq)
);

CREATE TABLE IF NOT EXISTS ap_qm_responses (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    risk_id     UUID NOT NULL REFERENCES ap_qm_risks (id),
    seq         INT NOT NULL,
    description TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    owner_name  VARCHAR(200),
    status      VARCHAR(8) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'RETIRED')),
    created_by  UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_qm_response_seq UNIQUE (risk_id, seq)
);

CREATE TABLE IF NOT EXISTS ap_qm_checks (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    response_id UUID NOT NULL REFERENCES ap_qm_responses (id),
    checked_on  DATE NOT NULL,
    result      VARCHAR(12) NOT NULL CHECK (result IN ('NO_ISSUES', 'ISSUES_NOTED')),
    note        TEXT,
    checked_by  UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_qm_check_note CHECK (result = 'NO_ISSUES' OR (note IS NOT NULL AND length(btrim(note)) > 0))
);

CREATE TABLE IF NOT EXISTS ap_qm_deficiencies (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    seq         INT NOT NULL,
    risk_id     UUID REFERENCES ap_qm_risks (id),
    response_id UUID REFERENCES ap_qm_responses (id),
    description TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    status      VARCHAR(12) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'REMEDIATING', 'CLOSED')),
    plan        TEXT,
    closing_note TEXT,
    raised_by   UUID NOT NULL,
    raised_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    closed_by   UUID,
    closed_on   DATE,
    CONSTRAINT uq_ap_qm_def_seq UNIQUE (tenant_id, seq),
    CONSTRAINT ck_ap_qm_def_plan CHECK (status = 'OPEN' OR (plan IS NOT NULL AND length(btrim(plan)) > 0)),
    CONSTRAINT ck_ap_qm_def_closed CHECK (status <> 'CLOSED' OR (closing_note IS NOT NULL AND length(btrim(closing_note)) > 0 AND closed_by IS NOT NULL AND closed_on IS NOT NULL AND closed_by <> raised_by))
);

CREATE TABLE IF NOT EXISTS ap_qm_history (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    entity      VARCHAR(12) NOT NULL CHECK (entity IN ('RISK', 'RESPONSE', 'CHECK', 'DEFICIENCY')),
    entity_id   UUID NOT NULL,
    action      VARCHAR(12) NOT NULL,
    note        TEXT,
    by_user     UUID NOT NULL,
    at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION ap_qm_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'This quality management record cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_qm_history_fixed ON ap_qm_history;
CREATE TRIGGER trg_ap_qm_history_fixed BEFORE UPDATE OR DELETE ON ap_qm_history FOR EACH ROW EXECUTE FUNCTION ap_qm_append_only();
DROP TRIGGER IF EXISTS trg_ap_qm_checks_fixed ON ap_qm_checks;
CREATE TRIGGER trg_ap_qm_checks_fixed BEFORE UPDATE OR DELETE ON ap_qm_checks FOR EACH ROW EXECUTE FUNCTION ap_qm_append_only();

CREATE OR REPLACE FUNCTION ap_qm_no_delete() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A quality management risk, response or deficiency cannot be deleted; retire or close it';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_qm_risks_nodelete ON ap_qm_risks;
CREATE TRIGGER trg_ap_qm_risks_nodelete BEFORE DELETE ON ap_qm_risks FOR EACH ROW EXECUTE FUNCTION ap_qm_no_delete();
DROP TRIGGER IF EXISTS trg_ap_qm_responses_nodelete ON ap_qm_responses;
CREATE TRIGGER trg_ap_qm_responses_nodelete BEFORE DELETE ON ap_qm_responses FOR EACH ROW EXECUTE FUNCTION ap_qm_no_delete();
DROP TRIGGER IF EXISTS trg_ap_qm_def_nodelete ON ap_qm_deficiencies;
CREATE TRIGGER trg_ap_qm_def_nodelete BEFORE DELETE ON ap_qm_deficiencies FOR EACH ROW EXECUTE FUNCTION ap_qm_no_delete();

CREATE OR REPLACE FUNCTION ap_qm_def_closed_fixed() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'CLOSED' THEN RAISE EXCEPTION 'A closed deficiency cannot be changed'; END IF;
    IF NEW.description IS DISTINCT FROM OLD.description OR NEW.raised_by IS DISTINCT FROM OLD.raised_by THEN
        RAISE EXCEPTION 'A deficiency description cannot be rewritten; raise a new one';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_qm_def_fixed ON ap_qm_deficiencies;
CREATE TRIGGER trg_ap_qm_def_fixed BEFORE UPDATE ON ap_qm_deficiencies FOR EACH ROW EXECUTE FUNCTION ap_qm_def_closed_fixed();
