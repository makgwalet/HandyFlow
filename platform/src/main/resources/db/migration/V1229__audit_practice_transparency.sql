-- Audit Practice: the firm's own transparency report. The firm writes the text; a firm leader other than the drafter approves it, and
-- the firm's figures at that moment are captured with it. Approved and published text and figures are fixed. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_transparency_reports (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    version      INT NOT NULL,
    period_label VARCHAR(100) NOT NULL CHECK (length(btrim(period_label)) > 0),
    body         TEXT NOT NULL CHECK (length(btrim(body)) > 0),
    status       VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'PUBLISHED', 'SUPERSEDED')),
    figures      JSONB,
    created_by   UUID NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    approved_by  UUID,
    approved_at  TIMESTAMPTZ,
    published_on DATE,
    published_by UUID,
    CONSTRAINT ck_ap_transp_approved CHECK (status = 'DRAFT' OR (figures IS NOT NULL AND approved_by IS NOT NULL AND approved_by <> created_by)),
    CONSTRAINT ck_ap_transp_published CHECK (status NOT IN ('PUBLISHED', 'SUPERSEDED') OR (published_on IS NOT NULL AND published_by IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_transp_version ON ap_transparency_reports (tenant_id, version);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_transp_one_open ON ap_transparency_reports (tenant_id) WHERE status IN ('DRAFT', 'APPROVED');

CREATE OR REPLACE FUNCTION ap_transparency_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'An approved or published transparency report cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'APPROVED' AND NEW.status = 'DRAFT' AND NEW.body IS NOT DISTINCT FROM OLD.body AND NEW.period_label IS NOT DISTINCT FROM OLD.period_label THEN
        RETURN NEW; -- approval withdrawn; the figures and approver are cleared by the update
    END IF;
    IF OLD.status <> 'DRAFT' AND (NEW.body IS DISTINCT FROM OLD.body OR NEW.period_label IS DISTINCT FROM OLD.period_label OR NEW.figures IS DISTINCT FROM OLD.figures OR NEW.approved_by IS DISTINCT FROM OLD.approved_by) THEN
        RAISE EXCEPTION 'An approved transparency report cannot be changed; withdraw the approval or write a new version';
    END IF;
    IF OLD.status IN ('PUBLISHED', 'SUPERSEDED') AND (NEW.published_on IS DISTINCT FROM OLD.published_on OR (NEW.status <> OLD.status AND NEW.status <> 'SUPERSEDED')) THEN
        RAISE EXCEPTION 'A published transparency report cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_transparency_fixed ON ap_transparency_reports;
CREATE TRIGGER trg_ap_transparency_fixed BEFORE UPDATE OR DELETE ON ap_transparency_reports
    FOR EACH ROW EXECUTE FUNCTION ap_transparency_fixed();
