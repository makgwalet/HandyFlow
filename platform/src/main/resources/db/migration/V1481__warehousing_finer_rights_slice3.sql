-- Warehousing finer rights, slice 3 (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, finding W-01).
--
-- Three new permissions. Nobody loses or gains anything by this migration:
--   WAREHOUSING_ADJUST        adjust a stock position directly, change stock status, raise or cancel an adjustment request
--                             (approving a request stays WAREHOUSING_ADJUST_APPROVE)
--   WAREHOUSING_INTEGRATIONS  webhook setup: create, change, delete, resume, rotate the secret, test, redeliver, read deliveries
--   WAREHOUSING_REPORTS       the operations summary, trend, inventory, movement, stock-alert and reservation reports (read only)
-- ADJUST goes to every role that holds WAREHOUSING_MANAGE or WAREHOUSING_ADMIN, which is who can do these things today.
-- INTEGRATIONS goes to every role that holds WAREHOUSING_ADMIN, because webhooks are admin-only today. REPORTS goes to every
-- role that holds WAREHOUSING_READ, MANAGE or ADMIN, who can read the reports today. The old rights keep working on the same
-- endpoints. Safe to run twice.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'WAREHOUSING_ADJUST',       'Adjust stock, change stock status, raise or cancel an adjustment request'),
    (gen_random_uuid(), 'WAREHOUSING_INTEGRATIONS', 'Set up and run warehouse webhooks'),
    (gen_random_uuid(), 'WAREHOUSING_REPORTS',      'View warehouse operations reports')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb,
       sensitivity = v.sensitivity, requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('WAREHOUSING_ADJUST',       'warehousing', 'adjustment',   'WRITE',  'FINANCIAL', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_INTEGRATIONS', 'warehousing', 'integrations', 'MANAGE', 'SENSITIVE', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_REPORTS',      'warehousing', 'reports',      'READ',   'NORMAL',    false, 'MODULE_ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name = 'WAREHOUSING_ADJUST'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name = 'WAREHOUSING_ADMIN'
  CROSS JOIN permissions np
 WHERE np.name = 'WAREHOUSING_INTEGRATIONS'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_READ', 'WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name = 'WAREHOUSING_REPORTS'
ON CONFLICT DO NOTHING;
