-- V1096: first slice of the Internal Audit permission split. Four narrower permissions, each granted to every role that holds the
-- permission it was split from, so nobody's access changes on the day this runs:
--   AUDIT_WORKPAPER_REVIEW   (review and sign off workpaper files)   <- AUDIT_MANAGE
--   AUDIT_RISK_OVERRIDE      (override a calculated risk score)      <- AUDIT_MANAGE
--   AUDIT_PLAN_APPROVE       (approve an annual audit plan)          <- AUDIT_ADMIN
--   AUDIT_EVIDENCE_READ_LOG  (see who took or checked a workpaper)   <- AUDIT_ADMIN
-- The endpoints accept the new permission or the old one. Removing the old ones from roles is a later, separate step.
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_WORKPAPER_REVIEW',  'Review and sign off Internal Audit workpaper files'),
    (gen_random_uuid(), 'AUDIT_RISK_OVERRIDE',     'Override a calculated audit risk score, with a reason'),
    (gen_random_uuid(), 'AUDIT_PLAN_APPROVE',      'Approve an annual internal audit plan'),
    (gen_random_uuid(), 'AUDIT_EVIDENCE_READ_LOG', 'See who downloaded or checked an Internal Audit workpaper file')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_WORKPAPER_REVIEW',  'internal-audit', 'workpaper', 'REVIEW',   'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_RISK_OVERRIDE',     'internal-audit', 'risk',      'OVERRIDE', 'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_PLAN_APPROVE',      'internal-audit', 'plan',      'APPROVE',  'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_EVIDENCE_READ_LOG', 'internal-audit', 'evidence',  'READ_LOG', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_MANAGE'
  JOIN permissions np ON np.name IN ('AUDIT_WORKPAPER_REVIEW', 'AUDIT_RISK_OVERRIDE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name IN ('AUDIT_PLAN_APPROVE', 'AUDIT_EVIDENCE_READ_LOG')
ON CONFLICT DO NOTHING;
