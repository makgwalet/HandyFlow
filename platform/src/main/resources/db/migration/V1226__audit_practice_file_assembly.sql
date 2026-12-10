-- Audit Practice: the record that an engagement file was assembled, with a retention date the firm chooses.
-- The record is fixed; the retention date can only be extended, with a reason kept in an append-only history. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_file_assembly (
    engagement_id   UUID PRIMARY KEY REFERENCES ap_engagements (id),
    tenant_id       UUID NOT NULL,
    assembled_on    DATE NOT NULL,
    retention_until DATE NOT NULL,
    note            TEXT NOT NULL CHECK (length(btrim(note)) > 0),
    recorded_by     UUID NOT NULL,
    recorded_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_file_retention CHECK (retention_until > assembled_on)
);

CREATE TABLE IF NOT EXISTS ap_file_assembly_history (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL REFERENCES ap_engagements (id),
    action          VARCHAR(10) NOT NULL CHECK (action IN ('ASSEMBLED', 'EXTENDED')),
    retention_until DATE NOT NULL,
    reason          TEXT,
    by_user         UUID NOT NULL,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION ap_file_assembly_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'The file assembly record cannot be deleted'; END IF;
    IF NEW.assembled_on IS DISTINCT FROM OLD.assembled_on OR NEW.note IS DISTINCT FROM OLD.note OR NEW.recorded_by IS DISTINCT FROM OLD.recorded_by
       OR NEW.engagement_id IS DISTINCT FROM OLD.engagement_id THEN
        RAISE EXCEPTION 'The file assembly record cannot be changed';
    END IF;
    IF NEW.retention_until < OLD.retention_until THEN
        RAISE EXCEPTION 'The retention date can only be extended, not shortened';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_file_assembly_fixed ON ap_file_assembly;
CREATE TRIGGER trg_ap_file_assembly_fixed BEFORE UPDATE OR DELETE ON ap_file_assembly
    FOR EACH ROW EXECUTE FUNCTION ap_file_assembly_fixed();

CREATE OR REPLACE FUNCTION ap_file_assembly_history_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The file assembly history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_file_assembly_history_fixed ON ap_file_assembly_history;
CREATE TRIGGER trg_ap_file_assembly_history_fixed BEFORE UPDATE OR DELETE ON ap_file_assembly_history
    FOR EACH ROW EXECUTE FUNCTION ap_file_assembly_history_fixed();
