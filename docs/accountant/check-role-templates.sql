-- Read-only. For each role that holds any Accountant permission, shows whether it still holds the two old broad
-- permissions and how many of the 19 split permissions (14 write, 5 read) it holds.
-- Roles with old_read or old_write = true are not narrowed yet. Nothing here changes data.
SELECT r.name AS role,
       BOOL_OR(p.name = 'ACCOUNTANT_READ')  AS old_read,
       BOOL_OR(p.name = 'ACCOUNTANT_WRITE') AS old_write,
       COUNT(*) FILTER (WHERE p.name IN ('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_FICA_READ', 'ACCOUNTANT_FINANCE_READ',
                                         'ACCOUNTANT_PRACTICE_READ', 'ACCOUNTANT_WORKPAPER_READ')) AS read_split_held,
       COUNT(*) FILTER (WHERE p.name IN ('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_PORTAL_MANAGE', 'ACCOUNTANT_PRACTICE_MANAGE',
                                         'ACCOUNTANT_FICA_WRITE', 'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_TAX_WRITE',
                                         'ACCOUNTANT_JOURNAL_WRITE', 'ACCOUNTANT_JOURNAL_POST', 'ACCOUNTANT_BILLING_WRITE',
                                         'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_TIME_WRITE', 'ACCOUNTANT_ENGAGEMENT_WRITE',
                                         'ACCOUNTANT_WORKPAPER_WRITE', 'ACCOUNTANT_WORKPAPER_REVIEW')) AS write_split_held
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions p ON p.id = rp.permission_id AND p.name LIKE 'ACCOUNTANT\_%'
 GROUP BY r.name
 ORDER BY r.name;
