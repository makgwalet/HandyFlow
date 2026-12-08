-- Read-only. Run before retire-legacy-permissions.sql. Changes nothing.
--
-- 1. Roles that still hold AUDIT_MANAGE or AUDIT_ADMIN, and whether each can lose it safely. A role is "ready" only when it holds every
--    permission the old one was split into (15 for MANAGE, 7 for ADMIN). A role that is not ready would lose access if the old permission
--    were removed, so the retirement script skips it.
SELECT r.name AS role,
       BOOL_OR(p.name = 'AUDIT_MANAGE') AS has_old_manage,
       BOOL_OR(p.name = 'AUDIT_ADMIN')  AS has_old_admin,
       COUNT(*) FILTER (WHERE p.name IN ('AUDIT_WORKPAPER_REVIEW', 'AUDIT_RISK_OVERRIDE', 'AUDIT_UNIVERSE_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE',
                                         'AUDIT_PLAN_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE', 'AUDIT_TESTING_MANAGE', 'AUDIT_WORKPAPER_MANAGE',
                                         'AUDIT_FINDING_MANAGE', 'AUDIT_REPORT_MANAGE', 'AUDIT_PROGRAMME_MANAGE', 'AUDIT_QUALITY_MANAGE', 'AUDIT_FOLLOWUP_MANAGE', 'AUDIT_MONITORING_MANAGE', 'AUDIT_ACTION_MANAGE')) AS manage_split_of_15,
       COUNT(*) FILTER (WHERE p.name IN ('AUDIT_PLAN_APPROVE', 'AUDIT_EVIDENCE_READ_LOG', 'AUDIT_FINDING_CLOSE', 'AUDIT_EXTERNAL_SHARE',
                                         'AUDIT_SETTINGS_MANAGE', 'AUDIT_REPORT_ISSUE', 'AUDIT_HEAD_APPROVE')) AS admin_split_of_7
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id AND p.name LIKE 'AUDIT\_%'
 GROUP BY r.name
HAVING BOOL_OR(p.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN'))
 ORDER BY r.name;

-- 2. Permissions the splits expect that do not exist in this database (a migration did not run). Should return no rows.
SELECT n AS missing_permission
  FROM unnest(ARRAY['AUDIT_WORKPAPER_REVIEW', 'AUDIT_RISK_OVERRIDE', 'AUDIT_PLAN_APPROVE', 'AUDIT_EVIDENCE_READ_LOG', 'AUDIT_UNIVERSE_MANAGE',
                    'AUDIT_RISK_REGISTER_MANAGE', 'AUDIT_PLAN_MANAGE', 'AUDIT_ENGAGEMENT_MANAGE', 'AUDIT_TESTING_MANAGE', 'AUDIT_WORKPAPER_MANAGE',
                    'AUDIT_FINDING_MANAGE', 'AUDIT_FINDING_CLOSE', 'AUDIT_EXTERNAL_SHARE', 'AUDIT_SETTINGS_MANAGE',
                    'AUDIT_REPORT_MANAGE', 'AUDIT_PROGRAMME_MANAGE', 'AUDIT_QUALITY_MANAGE', 'AUDIT_FOLLOWUP_MANAGE', 'AUDIT_MONITORING_MANAGE', 'AUDIT_ACTION_MANAGE', 'AUDIT_REPORT_ISSUE', 'AUDIT_HEAD_APPROVE']) AS n
 WHERE NOT EXISTS (SELECT 1 FROM permissions p WHERE p.name = n);

-- 3. Who holds the sensitive audit permissions, so the roles can be reviewed (this script removes nothing).
SELECT r.name AS role, p.name AS permission
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id
 WHERE p.name IN ('AUDIT_PLAN_APPROVE', 'AUDIT_FINDING_CLOSE', 'AUDIT_EXTERNAL_SHARE', 'AUDIT_SETTINGS_MANAGE', 'AUDIT_RISK_OVERRIDE', 'AUDIT_REPORT_ISSUE', 'AUDIT_HEAD_APPROVE')
 ORDER BY r.name, p.name;
