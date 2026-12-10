-- Audit Practice: files stored against an evidence item, one row per version, each with its SHA-256 hash.
-- The bytes live in the platform file store (storage_key); this table only holds what is needed to find them and to prove they are unchanged.
-- Append-only: a version cannot be changed or deleted, so a replacement file is a new version. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_evidence_files (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL,
    evidence_id     UUID NOT NULL REFERENCES ap_evidence (id),
    version         INTEGER NOT NULL CHECK (version >= 1),
    file_name       VARCHAR(255) NOT NULL CHECK (length(btrim(file_name)) > 0),
    content_type    VARCHAR(150),
    size_bytes      BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256          CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    storage_key     VARCHAR(500) NOT NULL CHECK (length(btrim(storage_key)) > 0),
    uploaded_by     UUID NOT NULL,
    uploaded_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_evidence_files_version UNIQUE (evidence_id, version)
);
CREATE INDEX IF NOT EXISTS idx_ap_evidence_files_engagement ON ap_evidence_files (tenant_id, engagement_id);

CREATE OR REPLACE FUNCTION ap_evidence_files_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A stored evidence file version cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_evidence_files_fixed ON ap_evidence_files;
CREATE TRIGGER trg_ap_evidence_files_fixed BEFORE UPDATE OR DELETE ON ap_evidence_files
    FOR EACH ROW EXECUTE FUNCTION ap_evidence_files_fixed();

-- The access log also records when a stored evidence file is downloaded.
ALTER TABLE ap_access_log DROP CONSTRAINT IF EXISTS ap_access_log_entity_type_check;
ALTER TABLE ap_access_log ADD CONSTRAINT ap_access_log_entity_type_check
    CHECK (entity_type IN ('WORKPAPER','INSPECTION_REPORT','TIME_REPORT','ENGAGEMENT_FILE','EVIDENCE_FILE'));
