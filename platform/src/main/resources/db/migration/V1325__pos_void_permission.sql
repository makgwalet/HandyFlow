-- POS: a narrower permission for voiding a sale. Re-runnable.
--
-- Voiding was POS_ADMIN only, so a supervisor who needed to void also got every administrator right. POS_VOID lets a
-- company grant just that. POS_ADMIN still opens the void route, so no existing role loses access, and no role is given
-- POS_VOID by this migration except each company's ADMIN role (as with the other POS permissions).
INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'POS_VOID', 'Void a completed POS sale (puts unrefunded stock back; the reason is recorded)',
        false, 'pos', NULL, 'VOID', 'FINANCIAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name = 'POS_VOID'
  AND NOT EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id);
