-- Warehousing finer rights, slice 2 (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, finding W-01).
--
-- Four new permissions. Nobody loses or gains anything by this migration:
--   WAREHOUSING_PICK_PACK     claim, release and complete tasks; record picked lines and packed orders; build packages
--   WAREHOUSING_COUNT         start a cycle count, enter counted quantities, submit it (approval stays COUNT_APPROVE)
--   WAREHOUSING_TARIFF_MANAGE draft storage tariffs and billing terms (approval stays TARIFF_APPROVE where it is switched on)
--   WAREHOUSING_CONFIG        change settings, warehouses, and billable-day rules and holidays
-- PICK_PACK and COUNT go to every role that holds WAREHOUSING_MANAGE or WAREHOUSING_ADMIN, which is who can do these things
-- today. TARIFF_MANAGE and CONFIG go to every role that holds WAREHOUSING_ADMIN, because these are admin-only today. The old
-- rights keep working on the same endpoints. Safe to run twice.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'WAREHOUSING_PICK_PACK',     'Pick and pack: claim and complete tasks, record picked lines, build packages'),
    (gen_random_uuid(), 'WAREHOUSING_COUNT',         'Start a cycle count, enter counted quantities and submit it for approval'),
    (gen_random_uuid(), 'WAREHOUSING_TARIFF_MANAGE', 'Draft storage tariffs and billing terms'),
    (gen_random_uuid(), 'WAREHOUSING_CONFIG',        'Change warehouse settings, warehouses, billable-day rules and holidays')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb,
       sensitivity = v.sensitivity, requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('WAREHOUSING_PICK_PACK',     'warehousing', 'picking',  'WRITE',  'NORMAL',    false, 'MODULE_ADMIN'),
    ('WAREHOUSING_COUNT',         'warehousing', 'count',    'WRITE',  'NORMAL',    false, 'MODULE_ADMIN'),
    ('WAREHOUSING_TARIFF_MANAGE', 'warehousing', 'tariff',   'MANAGE', 'FINANCIAL', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_CONFIG',        'warehousing', 'settings', 'MANAGE', 'SENSITIVE', false, 'MODULE_ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name IN ('WAREHOUSING_PICK_PACK', 'WAREHOUSING_COUNT')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name = 'WAREHOUSING_ADMIN'
  CROSS JOIN permissions np
 WHERE np.name IN ('WAREHOUSING_TARIFF_MANAGE', 'WAREHOUSING_CONFIG')
ON CONFLICT DO NOTHING;
