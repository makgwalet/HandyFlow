-- V1129: second slice of the Internal Audit permission split. Ten narrower permissions, each granted to every role that holds the permission it was split from,
-- so nobody's access changes on the day this runs:
--   AUDIT_UNIVERSE_MANAGE        <- AUDIT_MANAGE
--   AUDIT_RISK_REGISTER_MANAGE   <- AUDIT_MANAGE
--   AUDIT_PLAN_MANAGE            <- AUDIT_MANAGE
--   AUDIT_ENGAGEMENT_MANAGE      <- AUDIT_MANAGE
--   AUDIT_TESTING_MANAGE         <- AUDIT_MANAGE
--   AUDIT_WORKPAPER_MANAGE       <- AUDIT_MANAGE
--   AUDIT_FINDING_MANAGE         <- AUDIT_MANAGE
--   AUDIT_FINDING_CLOSE          <- AUDIT_ADMIN
--   AUDIT_EXTERNAL_SHARE         <- AUDIT_ADMIN
--   AUDIT_SETTINGS_MANAGE        <- AUDIT_ADMIN
-- The endpoints accept the new permission or the old one. Removing the old ones from roles is a later, separate step. Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_UNIVERSE_MANAGE', 'Create and change audit universe entries and record risk assessments'),
    (gen_random_uuid(), 'AUDIT_RISK_REGISTER_MANAGE', 'Create and change risks and controls and link them'),
    (gen_random_uuid(), 'AUDIT_PLAN_MANAGE', 'Create annual audit plans and add, change or remove plan entries'),
    (gen_random_uuid(), 'AUDIT_ENGAGEMENT_MANAGE', 'Start engagements, assign the team, set planning and specific materiality'),
    (gen_random_uuid(), 'AUDIT_TESTING_MANAGE', 'Plan samples, record tests and results, and record or dismiss exceptions'),
    (gen_random_uuid(), 'AUDIT_WORKPAPER_MANAGE', 'Create workpaper folders, upload, delete and restore files, review notes and links'),
    (gen_random_uuid(), 'AUDIT_FINDING_MANAGE', 'Raise findings, record management responses, resolve, reopen, and manage and validate action plans'),
    (gen_random_uuid(), 'AUDIT_FINDING_CLOSE', 'Close an audit finding'),
    (gen_random_uuid(), 'AUDIT_EXTERNAL_SHARE', 'Share a closed finding with an external auditor'),
    (gen_random_uuid(), 'AUDIT_SETTINGS_MANAGE', 'Change or reset Internal Audit settings such as risk bands')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_UNIVERSE_MANAGE', 'internal-audit', 'universe', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_RISK_REGISTER_MANAGE', 'internal-audit', 'risk-register', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_PLAN_MANAGE', 'internal-audit', 'plan', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_ENGAGEMENT_MANAGE', 'internal-audit', 'engagement', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_TESTING_MANAGE', 'internal-audit', 'testing', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_WORKPAPER_MANAGE', 'internal-audit', 'workpaper', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_FINDING_MANAGE', 'internal-audit', 'finding', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_FINDING_CLOSE', 'internal-audit', 'finding', 'CLOSE', 'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_EXTERNAL_SHARE', 'internal-audit', 'finding', 'SHARE_EXTERNAL', 'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_SETTINGS_MANAGE', 'internal-audit', 'settings', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_MANAGE'
  JOIN permissions np ON np.name IN ('AUDIT_UNIVERSE_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE', 'AUDIT_PLAN_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE', 'AUDIT_TESTING_MANAGE', 'AUDIT_WORKPAPER_MANAGE', 'AUDIT_FINDING_MANAGE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name IN ('AUDIT_FINDING_CLOSE', 'AUDIT_EXTERNAL_SHARE', 'AUDIT_SETTINGS_MANAGE')
ON CONFLICT DO NOTHING;
