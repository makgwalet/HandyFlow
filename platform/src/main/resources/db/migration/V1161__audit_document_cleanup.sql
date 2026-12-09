-- V1161: release of the legacy database copy of workpaper files after they have been moved to the Documents service (G6, last part).
-- Nothing in this migration touches file bytes. A file's database content is only blanked by the release endpoint, one verified file at a time,
-- and only when every condition in docs/internalaudit/02 (G6) is met.

ALTER TABLE audit_document_migration_items ADD COLUMN IF NOT EXISTS legacy_released_at TIMESTAMPTZ;
ALTER TABLE audit_document_migration_items ADD COLUMN IF NOT EXISTS legacy_released_by UUID;

-- The conditions that people (or the retrieval test) confirm. One current row per tenant and gate; confirming again replaces it.
CREATE TABLE IF NOT EXISTS audit_document_cleanup_gates (
    tenant_id    UUID NOT NULL REFERENCES tenants(id),
    gate         VARCHAR(30) NOT NULL,
    confirmed_by UUID NOT NULL,
    confirmed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    note         TEXT,
    PRIMARY KEY (tenant_id, gate),
    CONSTRAINT audit_doc_cleanup_gate_chk CHECK (gate IN ('RETRIEVAL_TESTED', 'BACKUPS_VERIFIED', 'OWNER_APPROVAL'))
);

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_DOCUMENT_CLEANUP', 'Confirm the cleanup conditions and release the old database copy of workpaper files')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_DOCUMENT_CLEANUP', 'internal-audit', 'document-cleanup', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name = 'AUDIT_DOCUMENT_CLEANUP'
ON CONFLICT DO NOTHING;
