-- V1018: CUSTOMER_UPDATE used to cover editing a customer AND creating webhooks that send lead data out, minting
-- API keys, changing routing, scoring and workflows, reading the audit log, setting sales targets and merging customers.
-- Those get their own permissions.
--
--   CRM_ADMIN           custom fields, scoring and routing rules, workflows
--   CRM_INTEGRATIONS    webhooks and lead-capture API keys
--   CRM_AUDIT_READ      the CRM audit log
--   CRM_TARGETS_MANAGE  set and clear sales targets
--   CUSTOMER_MERGE      merge two customers into one
--
-- Who gets them: every role that holds SETTINGS_MANAGE or CUSTOMER_DELETE (the people the screens treat as managers) and each
-- tenant's ADMIN role. A role that only held CUSTOMER_UPDATE keeps editing customers, contacts, opportunities and tasks but
-- loses these five. Give them out by hand where wanted.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'CRM_ADMIN',          'Manage CRM custom fields, scoring and routing rules and workflows',
     false, 'crm', NULL, 'ADMIN',  'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'CRM_INTEGRATIONS',   'Manage CRM webhooks and lead-capture API keys (they send lead data out or let outsiders create leads)',
     false, 'crm', NULL, 'MANAGE', 'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'CRM_AUDIT_READ',     'Read the CRM audit log',
     false, 'crm', NULL, 'READ',   'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'CRM_TARGETS_MANAGE', 'Set and clear CRM sales targets',
     false, 'crm', NULL, 'MANAGE', 'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'CUSTOMER_MERGE',     'Merge two customer records into one',
     false, 'crm', NULL, 'MERGE',  'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
FROM role_permissions rp
JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('SETTINGS_MANAGE', 'CUSTOMER_DELETE')
CROSS JOIN permissions np
WHERE np.name IN ('CRM_ADMIN', 'CRM_INTEGRATIONS', 'CRM_AUDIT_READ', 'CRM_TARGETS_MANAGE', 'CUSTOMER_MERGE')
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN'
  AND p.name IN ('CRM_ADMIN', 'CRM_INTEGRATIONS', 'CRM_AUDIT_READ', 'CRM_TARGETS_MANAGE', 'CUSTOMER_MERGE')
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
