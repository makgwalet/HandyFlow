-- Warehousing manual allocation (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, finding W-01 follow-on).
--
-- One new permission:
--   WAREHOUSING_ALLOCATE_MANUAL  choose which stock fills an order line by hand, while the order is being picked and before picking has started
-- It goes to every role that holds WAREHOUSING_MANAGE or WAREHOUSING_ADMIN, who can already re-allocate an order's lots today. The old
-- rights keep working on the same endpoint. Nothing else changes: orders still allocate first-expiry-first-out. Safe to run twice.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'WAREHOUSING_ALLOCATE_MANUAL', 'Choose which stock fills an order line by hand')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = 'warehousing', resource = 'allocation', verb = 'WRITE',
       sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'MODULE_ADMIN'
 WHERE p.name = 'WAREHOUSING_ALLOCATE_MANUAL';

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name = 'WAREHOUSING_ALLOCATE_MANUAL'
ON CONFLICT DO NOTHING;
