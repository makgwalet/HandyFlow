-- V1038: CREATIVE_MANAGE covered running jobs AND seeing margins, hourly rates, retainer fees and invoicing retainers.
-- CREATIVE_FINANCE takes the money side:
--   the Overview, profitability reports, retainers (view, change, invoice), a job's hourly rate and its other costs.
-- Logging time stays with CREATIVE_MANAGE.
--
-- Nobody loses access today: every role that holds CREATIVE_MANAGE gets CREATIVE_FINANCE too, and so does each ADMIN role.
-- Take it off the roles that should only run jobs.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'CREATIVE_FINANCE', 'See creative margins, rates and reports, manage retainers and invoice them',
        false, 'creative', NULL, 'FINANCE', 'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
FROM role_permissions rp
JOIN permissions old ON old.id = rp.permission_id AND old.name = 'CREATIVE_MANAGE'
CROSS JOIN permissions np
WHERE np.name = 'CREATIVE_FINANCE'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name = 'CREATIVE_FINANCE'
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
