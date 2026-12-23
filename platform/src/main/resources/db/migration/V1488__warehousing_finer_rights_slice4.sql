-- Warehousing finer rights, slice 4 (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, finding W-01).
--
-- Four new permissions. Nobody loses or gains anything by this migration:
--   WAREHOUSING_LOCATIONS     create, change, deactivate and reactivate storage locations (deleting one stays ADMIN only)
--   WAREHOUSING_FLOOR_MAP     generate, move, edit and extend the floor map layout
--   WAREHOUSING_REPLENISHMENT change or delete replenishment rules and run the replenishment sync
--   WAREHOUSING_ALERTS        acknowledge and resolve stock alerts, set and clear alert thresholds
-- Each goes to every role that holds WAREHOUSING_MANAGE or WAREHOUSING_ADMIN, which is who can do these things today. The old
-- rights keep working on the same endpoints. Reading stays under the READ rights. Safe to run twice.
-- Not part of this slice: an EXPORT right. The warehouse has no data export to guard (its PDFs are documents people with READ already
-- use), so adding one now would only be a right that does nothing.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'WAREHOUSING_LOCATIONS',     'Create, change, deactivate and reactivate warehouse storage locations'),
    (gen_random_uuid(), 'WAREHOUSING_FLOOR_MAP',     'Generate and edit the warehouse floor map layout'),
    (gen_random_uuid(), 'WAREHOUSING_REPLENISHMENT', 'Set replenishment rules and run the replenishment sync'),
    (gen_random_uuid(), 'WAREHOUSING_ALERTS',        'Acknowledge and resolve stock alerts and set alert thresholds')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb,
       sensitivity = v.sensitivity, requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('WAREHOUSING_LOCATIONS',     'warehousing', 'location',      'WRITE', 'NORMAL', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_FLOOR_MAP',     'warehousing', 'floor_map',     'WRITE', 'NORMAL', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_REPLENISHMENT', 'warehousing', 'replenishment', 'WRITE', 'NORMAL', false, 'MODULE_ADMIN'),
    ('WAREHOUSING_ALERTS',        'warehousing', 'stock_alert',   'WRITE', 'NORMAL', false, 'MODULE_ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')
  CROSS JOIN permissions np
 WHERE np.name IN ('WAREHOUSING_LOCATIONS', 'WAREHOUSING_FLOOR_MAP', 'WAREHOUSING_REPLENISHMENT', 'WAREHOUSING_ALERTS')
ON CONFLICT DO NOTHING;
