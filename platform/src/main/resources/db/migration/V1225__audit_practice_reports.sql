-- Audit Practice: the firm's report on an engagement. The firm writes the text; a partner on the team, who did not draft it,
-- approves it; issuing records the date. Approved and issued text is fixed. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_reports (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    version       INT NOT NULL,
    body          TEXT NOT NULL CHECK (length(btrim(body)) > 0),
    status        VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED', 'ISSUED', 'SUPERSEDED')),
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    report_date   DATE,
    approved_by   UUID,
    approved_at   TIMESTAMPTZ,
    issued_by     UUID,
    issued_on     DATE,
    superseded_at TIMESTAMPTZ,
    CONSTRAINT ck_ap_report_approved CHECK (status = 'DRAFT' OR (report_date IS NOT NULL AND approved_by IS NOT NULL AND approved_by <> created_by)),
    CONSTRAINT ck_ap_report_issued CHECK (status NOT IN ('ISSUED', 'SUPERSEDED') OR (issued_on IS NOT NULL AND issued_by IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_report_version ON ap_reports (engagement_id, version);
-- One report is in progress (draft, or approved and not yet issued) at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_report_one_open ON ap_reports (engagement_id) WHERE status IN ('DRAFT', 'APPROVED');

CREATE OR REPLACE FUNCTION ap_report_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'An approved or issued report cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'APPROVED' AND NEW.status = 'DRAFT' AND NEW.body IS NOT DISTINCT FROM OLD.body THEN
        RETURN NEW; -- approval withdrawn; the text is unchanged and the approver is cleared by the update
    END IF;
    IF OLD.status <> 'DRAFT' AND (NEW.body IS DISTINCT FROM OLD.body OR NEW.report_date IS DISTINCT FROM OLD.report_date OR NEW.approved_by IS DISTINCT FROM OLD.approved_by) THEN
        RAISE EXCEPTION 'An approved report cannot be changed; withdraw the approval or write a new version';
    END IF;
    IF OLD.status IN ('ISSUED', 'SUPERSEDED') AND (NEW.issued_on IS DISTINCT FROM OLD.issued_on OR (NEW.status <> OLD.status AND NEW.status <> 'SUPERSEDED')) THEN
        RAISE EXCEPTION 'An issued report cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_report_fixed ON ap_reports;
CREATE TRIGGER trg_ap_report_fixed BEFORE UPDATE OR DELETE ON ap_reports
    FOR EACH ROW EXECUTE FUNCTION ap_report_fixed();
