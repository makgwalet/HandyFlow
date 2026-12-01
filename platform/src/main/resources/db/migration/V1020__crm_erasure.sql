-- =============================================================================
-- V1020: POPIA right to erasure.
--   * customers.anonymised_at marks a record whose personal data was wiped (it stays deleted and cannot be restored).
--   * POPIA_ERASE permission: sensitive, granted to each tenant's ADMIN role only.
-- =============================================================================
ALTER TABLE customers ADD COLUMN IF NOT EXISTS anonymised_at TIMESTAMP;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'POPIA_ERASE', 'Erase a customer''s personal data under POPIA (cannot be undone)',
     false, 'crm', NULL, 'ERASE', 'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name = 'POPIA_ERASE'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
