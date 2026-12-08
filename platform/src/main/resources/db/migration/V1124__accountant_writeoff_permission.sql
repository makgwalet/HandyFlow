-- ACCT-34: writing off a bad debt gets its own permission. Before this anyone who could write fee notes could write one off.
-- Everyone who holds ACCOUNTANT_SIGNOFF (partners) is given it so nobody who could do it before loses the right.
INSERT INTO permissions (id, name, description)
VALUES (gen_random_uuid(), 'ACCOUNTANT_FEE_WRITEOFF', 'Write off the unpaid balance of a fee note as a bad debt')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'accountant', resource = 'fee_note', verb = 'WRITEOFF', sensitivity = 'FINANCIAL',
       requires_second_person = false, grantable_by = 'ADMIN'
 WHERE name = 'ACCOUNTANT_FEE_WRITEOFF';

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'
  JOIN permissions np ON np.name = 'ACCOUNTANT_FEE_WRITEOFF'
ON CONFLICT DO NOTHING;
