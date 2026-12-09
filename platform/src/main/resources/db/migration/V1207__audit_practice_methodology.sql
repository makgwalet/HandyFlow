-- Audit Practice: the firm's methodology library. Audit programmes and workpaper templates in versions.
-- A published version is fixed (the database refuses changes to it); a change is a new version. No content is supplied. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_method_templates (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    kind        VARCHAR(10) NOT NULL CHECK (kind IN ('PROGRAMME', 'WORKPAPER')),
    name        VARCHAR(200) NOT NULL,
    description TEXT,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_method_name ON ap_method_templates (tenant_id, kind, lower(name));

CREATE TABLE IF NOT EXISTS ap_method_versions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    template_id  UUID NOT NULL REFERENCES ap_method_templates (id),
    version      INT NOT NULL,
    status       VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),
    body         TEXT,
    created_by   UUID NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_by UUID,
    published_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_method_version ON ap_method_versions (template_id, version);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_method_one_draft ON ap_method_versions (template_id) WHERE status = 'DRAFT';
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_method_one_published ON ap_method_versions (template_id) WHERE status = 'PUBLISHED';

CREATE TABLE IF NOT EXISTS ap_method_procedures (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    version_id UUID NOT NULL REFERENCES ap_method_versions (id),
    seq        INT NOT NULL,
    title      VARCHAR(200) NOT NULL,
    objective  TEXT,
    assertion  VARCHAR(30) CHECK (assertion IS NULL OR assertion IN ('EXISTENCE', 'OCCURRENCE', 'COMPLETENESS', 'ACCURACY', 'VALUATION', 'RIGHTS_AND_OBLIGATIONS', 'CUT_OFF', 'CLASSIFICATION', 'PRESENTATION')),
    test_type  VARCHAR(20) CHECK (test_type IS NULL OR test_type IN ('INQUIRY', 'OBSERVATION', 'INSPECTION', 'RECALCULATION', 'REPERFORMANCE', 'ANALYTICAL', 'CONFIRMATION', 'OTHER'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_method_proc_seq ON ap_method_procedures (version_id, seq);

CREATE OR REPLACE FUNCTION ap_method_version_is_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'A published method version cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status <> 'DRAFT' AND NEW.body IS DISTINCT FROM OLD.body THEN
        RAISE EXCEPTION 'A published method version cannot be changed; start a new version';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ap_method_version_fixed ON ap_method_versions;
CREATE TRIGGER trg_ap_method_version_fixed BEFORE UPDATE OR DELETE ON ap_method_versions
    FOR EACH ROW EXECUTE FUNCTION ap_method_version_is_fixed();

CREATE OR REPLACE FUNCTION ap_method_procedure_is_fixed() RETURNS trigger AS $$
DECLARE v UUID; s VARCHAR(10);
BEGIN
    v := CASE WHEN TG_OP = 'DELETE' THEN OLD.version_id ELSE NEW.version_id END;
    SELECT status INTO s FROM ap_method_versions WHERE id = v;
    IF s IS NOT NULL AND s <> 'DRAFT' THEN RAISE EXCEPTION 'The procedures of a published method version cannot be changed; start a new version'; END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ap_method_procedure_fixed ON ap_method_procedures;
CREATE TRIGGER trg_ap_method_procedure_fixed BEFORE INSERT OR UPDATE OR DELETE ON ap_method_procedures
    FOR EACH ROW EXECUTE FUNCTION ap_method_procedure_is_fixed();
