-- Bookkeeping audit B10: staff could see every client. Client assignments, and the permissions around them.
--   BOOKKEEPING_ALL_CLIENTS  see every client. Granted to every role that holds any Bookkeeping permission, so nobody
--                            loses access on day one; take it off a role and its people see only the clients they are
--                            assigned to (same approach as ACCOUNTANT_ALL_CLIENTS).
--   BOOKKEEPING_ASSIGN       assign staff to clients (roles that hold BOOKKEEPING_ADMIN).
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'BOOKKEEPING_ALL_CLIENTS', 'See every client of the practice, not only the ones you are assigned to'),
    (gen_random_uuid(), 'BOOKKEEPING_ASSIGN',      'Assign staff to bookkeeping clients')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('BOOKKEEPING_ALL_CLIENTS', 'bookkeeping', 'all', 'CLIENTS', 'NORMAL', false, 'ADMIN'),
    ('BOOKKEEPING_ASSIGN',      'bookkeeping', 'assignment', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('BOOKKEEPING_READ', 'BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN')
  JOIN permissions np ON np.name = 'BOOKKEEPING_ALL_CLIENTS'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'BOOKKEEPING_ADMIN'
  JOIN permissions np ON np.name = 'BOOKKEEPING_ASSIGN'
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS bk_client_assignments (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    client_id   UUID NOT NULL REFERENCES bk_clients(id) ON DELETE CASCADE,
    user_id     UUID NOT NULL,
    role        VARCHAR(20) NOT NULL CHECK (role IN ('BOOKKEEPER', 'REVIEWER', 'MANAGER')),
    assigned_by UUID,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_bk_client_assignment UNIQUE (client_id, user_id, role)
);
CREATE INDEX IF NOT EXISTS idx_bk_client_assignments_user ON bk_client_assignments (tenant_id, user_id);
