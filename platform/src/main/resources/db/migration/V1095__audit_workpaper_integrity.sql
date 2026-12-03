-- V1095: integrity fingerprint and an append-only access log for Internal Audit workpaper files.
-- content_sha256 is the SHA-256 of the decoded file. New uploads record it; existing rows are filled in here (a row whose stored
-- content is not valid base64 keeps a NULL hash and is reported as "not recorded"). The access log can be added to but never changed or deleted.
-- Re-runnable.

ALTER TABLE audit_workpaper_files ADD COLUMN IF NOT EXISTS content_sha256 CHAR(64);

DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN SELECT id, file_content_base64 FROM audit_workpaper_files WHERE content_sha256 IS NULL AND file_content_base64 IS NOT NULL LOOP
        BEGIN
            UPDATE audit_workpaper_files SET content_sha256 = encode(sha256(decode(r.file_content_base64, 'base64')), 'hex') WHERE id = r.id;
        EXCEPTION WHEN OTHERS THEN
            RAISE NOTICE 'audit_workpaper_files % has content that is not valid base64; hash left empty', r.id;
        END;
    END LOOP;
END $$;

COMMENT ON COLUMN audit_workpaper_files.content_sha256 IS 'SHA-256 (hex) of the decoded file at upload. NULL when it could not be worked out. Detects later change; it does not prove the file is authentic.';

CREATE TABLE IF NOT EXISTS audit_workpaper_access_log (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   UUID        NOT NULL,
    file_id     UUID        NOT NULL,
    user_id     UUID,
    action      VARCHAR(30) NOT NULL CHECK (action IN ('DOWNLOAD', 'INTEGRITY_CHECK', 'INTEGRITY_FAILED')),
    sha256_seen CHAR(64),
    at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_wp_access_file ON audit_workpaper_access_log (tenant_id, file_id, at DESC);

CREATE OR REPLACE FUNCTION audit_workpaper_access_log_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_workpaper_access_log is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_workpaper_access_log_immutable ON audit_workpaper_access_log;
CREATE TRIGGER trg_audit_workpaper_access_log_immutable BEFORE UPDATE OR DELETE ON audit_workpaper_access_log
    FOR EACH ROW EXECUTE FUNCTION audit_workpaper_access_log_immutable();
