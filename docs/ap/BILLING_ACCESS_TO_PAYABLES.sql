-- Accounts Payable: who gets in with the Billing rights (BILLING_READ, BILLING_MANAGE) and would lose access when Payables stops accepting them.
-- Reads only; run it as it is in any SQL window, over all companies. Both queries empty: nobody loses anything.

-- 1. The people. "gets_in_with" is what they use now, "is_missing" is the Payables right they do not have, "loses" is what stops working.
WITH held AS (
    SELECT u.tenant_id, u.id, u.email, trim(concat_ws(' ', u.first_name, u.last_name)) AS person, u.status,
           bool_or(p.name = 'BILLING_READ') AS b_read, bool_or(p.name = 'BILLING_MANAGE') AS b_manage, bool_or(p.name = 'AP_READ') AS ap_read, bool_or(p.name = 'AP_MANAGE') AS ap_manage,
           string_agg(DISTINCT r.name, ', ') FILTER (WHERE p.name IN ('BILLING_READ', 'BILLING_MANAGE')) AS roles
      FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id JOIN role_permissions rp ON rp.role_id = r.id JOIN permissions p ON p.id = rp.permission_id
     GROUP BY u.tenant_id, u.id, u.email, u.first_name, u.last_name, u.status
)
SELECT t.name AS company, h.person, h.email, h.status, h.roles AS through_role,
       concat_ws(', ', CASE WHEN h.b_read AND NOT h.ap_read THEN 'BILLING_READ' END, CASE WHEN h.b_manage AND NOT h.ap_manage THEN 'BILLING_MANAGE' END) AS gets_in_with,
       concat_ws(', ', CASE WHEN h.b_read AND NOT h.ap_read THEN 'AP_READ' END, CASE WHEN h.b_manage AND NOT h.ap_manage THEN 'AP_MANAGE' END) AS is_missing,
       concat_ws('; ', CASE WHEN h.b_read AND NOT h.ap_read THEN 'seeing bills, batches, bank details and reports' END, CASE WHEN h.b_manage AND NOT h.ap_manage THEN 'capturing and changing bills, making and cancelling batches' END) AS loses
  FROM held h JOIN tenants t ON t.id = h.tenant_id
 WHERE (h.b_read AND NOT h.ap_read) OR (h.b_manage AND NOT h.ap_manage)
 ORDER BY 1, 2;

-- 2. The roles behind it, also those nobody has at the moment. For each: add the Payables right (Settings, Roles), or leave it, on purpose.
SELECT t.name AS company, r.name AS role, string_agg(p.name, ', ' ORDER BY p.name) FILTER (WHERE p.name LIKE 'BILLING\_%') AS billing_rights, string_agg(p.name, ', ' ORDER BY p.name) FILTER (WHERE p.name LIKE 'AP\_%') AS payables_rights,
       (SELECT count(*) FROM user_roles ur WHERE ur.role_id = r.id) AS people
  FROM roles r JOIN tenants t ON t.id = r.tenant_id JOIN role_permissions rp ON rp.role_id = r.id JOIN permissions p ON p.id = rp.permission_id
 WHERE p.name IN ('BILLING_READ', 'BILLING_MANAGE', 'AP_READ', 'AP_MANAGE')
 GROUP BY t.name, r.id, r.name
HAVING (bool_or(p.name = 'BILLING_READ') AND NOT bool_or(p.name = 'AP_READ')) OR (bool_or(p.name = 'BILLING_MANAGE') AND NOT bool_or(p.name = 'AP_MANAGE'))
 ORDER BY 1, 2;
