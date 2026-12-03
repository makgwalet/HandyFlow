-- Read-only. Run before retire-legacy-permissions.sql. Changes nothing.
--
-- 1. Roles that still hold ACCOUNTANT_WRITE or ACCOUNTANT_READ, and whether each can lose it safely. A role is "ready" only
--    when it holds every permission the old one was split into (14 for WRITE, 5 for READ). A role that is not ready would
--    lose access if the old permission were removed, so the retirement script skips it.
SELECT r.name AS role,
       BOOL_OR(p.name = 'ACCOUNTANT_WRITE') AS has_old_write,
       BOOL_OR(p.name = 'ACCOUNTANT_READ')  AS has_old_read,
       COUNT(*) FILTER (WHERE p.name IN ('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_PORTAL_MANAGE', 'ACCOUNTANT_PRACTICE_MANAGE',
                                         'ACCOUNTANT_FICA_WRITE', 'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_TAX_WRITE',
                                         'ACCOUNTANT_JOURNAL_WRITE', 'ACCOUNTANT_JOURNAL_POST', 'ACCOUNTANT_BILLING_WRITE',
                                         'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_TIME_WRITE', 'ACCOUNTANT_ENGAGEMENT_WRITE',
                                         'ACCOUNTANT_WORKPAPER_WRITE', 'ACCOUNTANT_WORKPAPER_REVIEW')) AS write_split_of_14,
       COUNT(*) FILTER (WHERE p.name IN ('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_FICA_READ', 'ACCOUNTANT_FINANCE_READ',
                                         'ACCOUNTANT_PRACTICE_READ', 'ACCOUNTANT_WORKPAPER_READ')) AS read_split_of_5
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id AND p.name LIKE 'ACCOUNTANT\_%'
 GROUP BY r.name
HAVING BOOL_OR(p.name IN ('ACCOUNTANT_WRITE', 'ACCOUNTANT_READ'))
 ORDER BY r.name;

-- 2. Roles that hold ACCOUNTANT_READ but not ACCOUNTANT_ALL_CLIENTS. They only see assigned clients (V395 granted
--    ALL_CLIENTS to every READ holder at the time). Informational: removing READ does not change this.
SELECT DISTINCT r.name AS role
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_READ'
 WHERE NOT EXISTS (SELECT 1 FROM role_permissions x JOIN permissions xp ON xp.id = x.permission_id
                    WHERE x.role_id = r.id AND xp.name = 'ACCOUNTANT_ALL_CLIENTS')
 ORDER BY 1;

-- 3. Who holds the sensitive permissions the 2026-12-03 decision says an Administrator should not get by default:
--    journal posting, FICA approval, workpaper review (and payment recording, only where needed). Review these roles;
--    this script does not remove them.
SELECT r.name AS role, p.name AS permission
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id
 WHERE p.name IN ('ACCOUNTANT_JOURNAL_POST', 'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_WORKPAPER_REVIEW', 'ACCOUNTANT_PAYMENT_RECORD')
 ORDER BY r.name, p.name;
