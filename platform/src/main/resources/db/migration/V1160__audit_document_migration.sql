-- V1160: tracking for moving workpaper file bytes into the Documents service (G6, first part: discovery and mapping only; nothing is copied by this migration or this patch).
-- One row per stored file version. Identity is (tenant, workpaper, source file): workpaper_id is the first version of the file's lineage (same folder and name), source_file_id is the stored row.
-- The source row in audit_workpaper_files is never changed by this process. Statuses are listed in docs/internalaudit/02 (G6).

CREATE TABLE IF NOT EXISTS audit_document_migration_items (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id                UUID NOT NULL REFERENCES tenants(id),
    engagement_id            UUID NOT NULL REFERENCES audit_engagements(id),
    workpaper_id             UUID NOT NULL,
    source_file_id           UUID NOT NULL REFERENCES audit_workpaper_files(id),
    version_number           INTEGER NOT NULL,
    file_name                VARCHAR(300) NOT NULL,
    source_deleted           BOOLEAN NOT NULL DEFAULT FALSE,
    source_content_type      VARCHAR(100),
    source_size_bytes        BIGINT,
    source_sha256            VARCHAR(64),
    recorded_sha256          VARCHAR(64),
    source_updated_at        TIMESTAMP,
    status                   VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    reason                   TEXT,
    document_id              UUID,
    document_version_no      INTEGER,
    destination_sha256       VARCHAR(64),
    destination_size_bytes   BIGINT,
    destination_content_type VARCHAR(100),
    destination_stored_at    TIMESTAMPTZ,
    attempts                 INTEGER NOT NULL DEFAULT 0,
    excluded_by              UUID,
    excluded_at              TIMESTAMPTZ,
    discovered_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    copied_at                TIMESTAMPTZ,
    verified_at              TIMESTAMPTZ,
    cutover_at               TIMESTAMPTZ,
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT audit_doc_migration_status_chk CHECK (status IN ('PENDING', 'COPYING', 'COPIED', 'VERIFIED', 'CUTOVER', 'FAILED', 'VERIFICATION_FAILED', 'MANUAL_REVIEW_REQUIRED', 'EXCLUDED'))
);
-- Running discovery again can never make a second row for the same stored file.
CREATE UNIQUE INDEX IF NOT EXISTS ux_audit_doc_migration_identity ON audit_document_migration_items (tenant_id, workpaper_id, source_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_audit_doc_migration_source ON audit_document_migration_items (source_file_id);
CREATE INDEX IF NOT EXISTS ix_audit_doc_migration_status ON audit_document_migration_items (tenant_id, status);
CREATE INDEX IF NOT EXISTS ix_audit_doc_migration_workpaper ON audit_document_migration_items (tenant_id, workpaper_id, version_number);

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_DOCUMENT_MIGRATE', 'See and run the move of workpaper files into the Documents service')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_DOCUMENT_MIGRATE', 'internal-audit', 'document-migration', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Held by administrators from the start; anyone else is given it on purpose.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name = 'AUDIT_DOCUMENT_MIGRATE'
ON CONFLICT DO NOTHING;
