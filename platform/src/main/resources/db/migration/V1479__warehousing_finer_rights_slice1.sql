-- Warehousing finer rights, slice 1 (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, finding W-01).
--
-- Three new permissions. Nobody loses or gains anything by this migration:
--   WAREHOUSING_RECEIVE         receive goods against an inbound shipment, record unexpected lines, close a shipment
--   WAREHOUSING_DISPATCH        build, load and dispatch manifests, record proof of delivery
--   WAREHOUSING_BILLING_PREPARE prepare (generate) a client invoice
-- RECEIVE and DISPATCH are granted to every role that holds WAREHOUSING_MANAGE or WAREHOUSING_ADMIN, which is who can do
-- these things today. BILLING_PREPARE is granted to every role that holds WAREHOUSING_ADMIN, because preparing an invoice is
-- admin-only today. The old rights keep working on the same endpoints. Safe to run twice.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'WAREHOUSING_RECEIVE',         'Receive goods against an inbound shipment and close it'),
    (gen_random_uuid(), 'WAREHOUSING_DISPATCH',        'Build, load and dispatch manifests and record proof of delivery'),
    (gen_random_uuid(), 'WAREHOUSING_BILLING_PREPARE', 'Prepare a client storage and handling invoice for a second person to approve')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb,
       sensitivity = v.sensitivity, requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('WAREHOUSING_RECEIVE',         'warehousing', 'receiving', 'WRITE',   'NORMAL',    false, 'MODULE_ADMIN'),
    ('WAREHOUSING_DISPATCH',        'warehousing', 'dispatch',  'WRITE',   'NORMAL',    false, 'MODULE_ADMIN'),
    ('WAREHOUSING_BILLING_PREPARE', 'warehousing', 'billing',   'PREPARE', 'FINANCIAL', false, 'MODULE_ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name IN ('WAREHOUSING_RECEIVE', 'WAREHOUSING_DISPATCH')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name = 'WAREHOUSING_ADMIN'
  CROSS JOIN permissions np
 WHERE np.name = 'WAREHOUSING_BILLING_PREPARE'
ON CONFLICT DO NOTHING;
