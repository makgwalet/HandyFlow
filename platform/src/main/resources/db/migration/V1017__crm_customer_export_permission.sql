-- V1017: exporting customer data gets its own permission. Until now anyone who could read customers could download all of them.
--
-- Nothing changes for the people who handled exports until now: the permission goes to every role that holds
-- SETTINGS_MANAGE or CUSTOMER_DELETE (the people the screens treat as managers) and to each tenant's ADMIN role.
-- Roles that only held CUSTOMER_READ no longer get the Export button's data. Give them CUSTOMER_EXPORT by hand where wanted.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'CUSTOMER_EXPORT', 'Download customer data as CSV (every export is written to the CRM audit log)',
     false, 'crm', NULL, 'EXPORT', 'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
FROM role_permissions rp
JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('SETTINGS_MANAGE', 'CUSTOMER_DELETE')
CROSS JOIN permissions np
WHERE np.name = 'CUSTOMER_EXPORT'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name = 'CUSTOMER_EXPORT'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
