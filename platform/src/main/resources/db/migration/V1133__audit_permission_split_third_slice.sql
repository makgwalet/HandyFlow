-- V1133: third slice of the Internal Audit permission split. Eight narrower permissions, so that no endpoint depends on AUDIT_MANAGE or AUDIT_ADMIN alone.
--   AUDIT_REPORT_MANAGE      <- AUDIT_MANAGE or AUDIT_ADMIN   (draft reports, factual-accuracy review, recipients; these endpoints took either)
--   AUDIT_PROGRAMME_MANAGE   <- AUDIT_MANAGE or AUDIT_ADMIN   (apply a programme, edit its steps, raise a finding from a step)
--   AUDIT_QUALITY_MANAGE     <- AUDIT_MANAGE or AUDIT_ADMIN   (engagement quality reviews)
--   AUDIT_FOLLOWUP_MANAGE    <- AUDIT_MANAGE or AUDIT_ADMIN   (follow-up engagements)
--   AUDIT_MONITORING_MANAGE  <- AUDIT_MANAGE or AUDIT_ADMIN   (run the monitoring scan, review alerts)
--   AUDIT_ACTION_MANAGE      <- AUDIT_MANAGE                  (decide extension requests, request or complete as a manager, see validation tasks)
--   AUDIT_REPORT_ISSUE       <- AUDIT_ADMIN                   (issue a report)
--   AUDIT_HEAD_APPROVE       <- AUDIT_ADMIN                   (head of audit: decide a third-or-later extension, waive the workpaper separation rule)
-- Each is granted to every role that held the permission it was split from, so nobody's access changes on the day this runs.
-- Endpoints accept the new permission or the old one. Removing the old ones from roles is a later step (docs/internalaudit/retire-legacy-permissions.sql). Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_REPORT_MANAGE', 'Draft engagement reports, run the factual-accuracy review and name recipients'),
    (gen_random_uuid(), 'AUDIT_PROGRAMME_MANAGE', 'Apply audit programmes, edit programme steps and raise findings from them'),
    (gen_random_uuid(), 'AUDIT_QUALITY_MANAGE', 'Appoint and complete engagement quality reviews'),
    (gen_random_uuid(), 'AUDIT_FOLLOWUP_MANAGE', 'Start follow-up engagements and assess findings in them'),
    (gen_random_uuid(), 'AUDIT_MONITORING_MANAGE', 'Run the continuous-monitoring scan and review its alerts'),
    (gen_random_uuid(), 'AUDIT_ACTION_MANAGE', 'Decide extension requests, complete actions as a manager and see actions waiting for validation'),
    (gen_random_uuid(), 'AUDIT_REPORT_ISSUE', 'Issue an engagement report'),
    (gen_random_uuid(), 'AUDIT_HEAD_APPROVE', 'Head of Internal Audit approvals: decide repeat extensions and waive the workpaper separation rule')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_REPORT_MANAGE', 'internal-audit', 'report', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_PROGRAMME_MANAGE', 'internal-audit', 'programme', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_QUALITY_MANAGE', 'internal-audit', 'quality-review', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_FOLLOWUP_MANAGE', 'internal-audit', 'follow-up', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_MONITORING_MANAGE', 'internal-audit', 'monitoring', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_ACTION_MANAGE', 'internal-audit', 'action', 'MANAGE', 'NORMAL', false, 'ADMIN'),
    ('AUDIT_REPORT_ISSUE', 'internal-audit', 'report', 'ISSUE', 'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_HEAD_APPROVE', 'internal-audit', 'head-of-audit', 'APPROVE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN')
  JOIN permissions np ON np.name IN ('AUDIT_REPORT_MANAGE', 'AUDIT_PROGRAMME_MANAGE', 'AUDIT_QUALITY_MANAGE', 'AUDIT_FOLLOWUP_MANAGE', 'AUDIT_MONITORING_MANAGE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_MANAGE'
  JOIN permissions np ON np.name IN ('AUDIT_ACTION_MANAGE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name IN ('AUDIT_REPORT_ISSUE', 'AUDIT_HEAD_APPROVE')
ON CONFLICT DO NOTHING;
