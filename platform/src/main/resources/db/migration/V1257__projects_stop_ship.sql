-- PRJ-1 stop-ship fixes from the Projects audit of 11 Dec 2026.

-- 1. Per-tenant choice: are projects limited to the people on them?
--    Existing tenants are set to FALSE so nobody loses sight of a project the day this is deployed;
--    a tenant with no row (every new tenant) is restricted. A PM_ADMIN turns it on in settings.
CREATE TABLE IF NOT EXISTS project_settings (
    tenant_id            UUID        NOT NULL PRIMARY KEY,
    restrict_to_members  BOOLEAN     NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO project_settings (tenant_id, restrict_to_members)
SELECT t.id, FALSE FROM tenants t
ON CONFLICT (tenant_id) DO NOTHING;

-- 2. Client portal links are off unless the project manager shares them.
ALTER TABLE projects ALTER COLUMN portal_enabled SET DEFAULT FALSE;

--    Links that never expire (projects made before V569) now expire in 30 days; managers can rotate to get a new one.
UPDATE projects
   SET portal_token_expires_at = now() + INTERVAL '30 days'
 WHERE portal_enabled = TRUE AND portal_token_expires_at IS NULL;

-- 3. A tenant ADMIN can complete, close, cancel and reopen projects, assign resources and edit budgets.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name = 'PM_ADMIN'
ON CONFLICT DO NOTHING;
