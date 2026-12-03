-- check-crm-permissions.sql
-- READ ONLY. Shows who holds the CRM permissions, so a role review does not need guessing.
-- Run in psql against the application database. Nothing here changes data.
-- Background: docs/crm/05-PERMISSIONS-AND-ACCESS.md

-- 1. Every CRM permission and the roles that hold it, per account.
SELECT r.tenant_id,
       r.name                                   AS role,
       count(DISTINCT ur.user_id)               AS users_in_role,
       string_agg(p.name, ', ' ORDER BY p.name) AS crm_permissions
FROM roles r
JOIN role_permissions rp ON rp.role_id = r.id
JOIN permissions p       ON p.id = rp.permission_id
LEFT JOIN user_roles ur  ON ur.role_id = r.id
WHERE p.name ~ '^(CRM_|CUSTOMER_|POPIA_)'
GROUP BY r.tenant_id, r.name
ORDER BY r.tenant_id, r.name;

-- 2. Roles that can edit customers but hold none of the tools V1018 split out.
--    These are the roles that lost CRM_ADMIN, CRM_INTEGRATIONS, CRM_AUDIT_READ, CRM_TARGETS_MANAGE and CUSTOMER_MERGE.
--    Expected for ordinary salespeople. Look again if a manager role appears here.
SELECT r.tenant_id, r.name AS role
FROM roles r
WHERE EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
               WHERE rp.role_id = r.id AND p.name = 'CUSTOMER_UPDATE')
  AND NOT EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
                   WHERE rp.role_id = r.id
                     AND p.name IN ('CRM_ADMIN', 'CRM_INTEGRATIONS', 'CRM_AUDIT_READ', 'CRM_TARGETS_MANAGE', 'CUSTOMER_MERGE'))
ORDER BY r.tenant_id, r.name;

-- 3. The sensitive ones, by name of person: who can erase, export, or send data out of the system.
SELECT r.tenant_id, p.name AS permission, u.email
FROM permissions p
JOIN role_permissions rp ON rp.permission_id = p.id
JOIN roles r             ON r.id = rp.role_id
JOIN user_roles ur       ON ur.role_id = r.id
JOIN users u             ON u.id = ur.user_id
WHERE p.name IN ('POPIA_ERASE', 'POPIA_EXPORT', 'CUSTOMER_EXPORT', 'CRM_INTEGRATIONS')
ORDER BY r.tenant_id, p.name, u.email;

-- 4. A CRM permission that is missing from the catalogue (should return no rows once the migrations have run).
SELECT expected.name AS missing_permission
FROM (VALUES ('CUSTOMER_READ'), ('CUSTOMER_CREATE'), ('CUSTOMER_UPDATE'), ('CUSTOMER_DELETE'), ('CUSTOMER_EXPORT'),
             ('CUSTOMER_MERGE'), ('CRM_ADMIN'), ('CRM_INTEGRATIONS'), ('CRM_AUDIT_READ'), ('CRM_TARGETS_MANAGE'),
             ('POPIA_EXPORT'), ('POPIA_ERASE')) AS expected(name)
WHERE NOT EXISTS (SELECT 1 FROM permissions p WHERE p.name = expected.name);
