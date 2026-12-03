-- Run after V1082 has been applied. Both queries should return no rows.
-- 1. A role that holds ACCOUNTANT_WRITE but is missing one of the 14 permissions that replace it.
SELECT r.name AS role, np.name AS missing_permission
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions w ON w.id = rp.permission_id AND w.name = 'ACCOUNTANT_WRITE'
 CROSS JOIN permissions np
 WHERE np.name IN ('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_PORTAL_MANAGE', 'ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_FICA_WRITE',
                   'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_TAX_WRITE', 'ACCOUNTANT_JOURNAL_WRITE', 'ACCOUNTANT_JOURNAL_POST',
                   'ACCOUNTANT_BILLING_WRITE', 'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_TIME_WRITE', 'ACCOUNTANT_ENGAGEMENT_WRITE',
                   'ACCOUNTANT_WORKPAPER_WRITE', 'ACCOUNTANT_WORKPAPER_REVIEW')
   AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = np.id);

-- 2. A role that holds one of the new permissions without ACCOUNTANT_WRITE (expected only after you narrow a role on purpose).
SELECT DISTINCT r.name AS role, np.name AS permission
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions np ON np.id = rp.permission_id AND np.name LIKE 'ACCOUNTANT\_%' AND np.name NOT IN
       ('ACCOUNTANT_READ', 'ACCOUNTANT_WRITE', 'ACCOUNTANT_SIGNOFF', 'ACCOUNTANT_ASSIGN', 'ACCOUNTANT_ALL_CLIENTS')
 WHERE NOT EXISTS (SELECT 1 FROM role_permissions y JOIN permissions yp ON yp.id = y.permission_id
                    WHERE y.role_id = r.id AND yp.name = 'ACCOUNTANT_WRITE');
