-- V1158: entity scoping for Internal Audit (G9, third part). A company switch, off by default, like engagement scoping.
-- When on, a person without cross-entity access sees an engagement only if everything in its scope list (V1157) is covered by one of their entity assignments (V1156).
-- Engagements with no scope list are not limited by it, so turning the switch on hides nothing that was never scoped.
-- AUDIT_CROSS_ENTITY_READ is given to roles that already see every engagement (AUDIT_ADMIN, AUDIT_HEAD_APPROVE), so nobody who sees everything today loses it.

ALTER TABLE audit_access_settings ADD COLUMN IF NOT EXISTS entity_scoping BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_CROSS_ENTITY_READ', 'See engagements in every legal entity when entity scoping is on, without being assigned to each entity')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_CROSS_ENTITY_READ', 'internal-audit', 'entity-scope', 'READ_ALL', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')
  JOIN permissions np ON np.name = 'AUDIT_CROSS_ENTITY_READ'
ON CONFLICT DO NOTHING;
