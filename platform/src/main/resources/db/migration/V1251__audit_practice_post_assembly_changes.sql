-- Audit Practice: a log of what was added to or changed in an engagement file after it was recorded as assembled, with the reason and the
-- partner or manager who recorded it. Append-only: an entry cannot be changed or deleted. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_post_assembly_changes (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL REFERENCES ap_file_assembly (engagement_id),
    made_on         DATE NOT NULL,
    made_by         VARCHAR(200) NOT NULL CHECK (length(btrim(made_by)) > 0),
    description     TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    reason          TEXT NOT NULL CHECK (length(btrim(reason)) > 0),
    recorded_by     UUID NOT NULL,
    recorded_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_post_assembly_changes ON ap_post_assembly_changes (tenant_id, engagement_id);

CREATE OR REPLACE FUNCTION ap_post_assembly_changes_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A post-assembly entry cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_post_assembly_changes_fixed ON ap_post_assembly_changes;
CREATE TRIGGER trg_ap_post_assembly_changes_fixed BEFORE UPDATE OR DELETE ON ap_post_assembly_changes
    FOR EACH ROW EXECUTE FUNCTION ap_post_assembly_changes_fixed();
