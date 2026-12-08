-- V1148: minutes of a held committee meeting (gap G18). Written by the head of audit, approved once, then frozen. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_committee_minutes (
    meeting_id  UUID PRIMARY KEY REFERENCES audit_committee_meetings (id),
    tenant_id   UUID          NOT NULL,
    body        VARCHAR(20000) NOT NULL,
    status      VARCHAR(8)    NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED')),
    updated_by  UUID,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    approved_by UUID,
    approved_at TIMESTAMPTZ,
    CONSTRAINT chk_audit_minutes_approved CHECK ((status = 'APPROVED') = (approved_by IS NOT NULL AND approved_at IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_audit_committee_minutes_tenant ON audit_committee_minutes (tenant_id);

-- Approved minutes are never changed or removed.
CREATE OR REPLACE FUNCTION audit_committee_minutes_frozen() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'APPROVED' THEN
        RAISE EXCEPTION 'Approved committee minutes cannot be changed or removed';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_committee_minutes_frozen ON audit_committee_minutes;
CREATE TRIGGER trg_audit_committee_minutes_frozen BEFORE UPDATE OR DELETE ON audit_committee_minutes FOR EACH ROW EXECUTE FUNCTION audit_committee_minutes_frozen();
