-- V1505: shared payment-event intake, part 2 (patch 1014): the right to manage payment-event endpoints and the queue. Company ADMIN roles only.
-- Safe to run twice.
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'PAYMENT_EVENTS_MANAGE', 'Create, rotate and revoke payment notification endpoints and handle received payment events')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'platform', resource = 'payment-events', verb = 'MANAGE', sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'MODULE_ADMIN'
 WHERE name = 'PAYMENT_EVENTS_MANAGE';

WITH wanted AS (
    SELECT r.id AS role_id, p.id AS permission_id FROM roles r CROSS JOIN permissions p
     WHERE r.name = 'ADMIN' AND p.name = 'PAYMENT_EVENTS_MANAGE'
),
granted AS (
    INSERT INTO role_permissions (role_id, permission_id)
    SELECT w.role_id, w.permission_id FROM wanted w
     WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = w.role_id AND x.permission_id = w.permission_id)
    RETURNING role_id
)
UPDATE tenants t
   SET token_version = t.token_version + 1
 WHERE t.id IN (SELECT r.tenant_id FROM roles r WHERE r.id IN (SELECT role_id FROM granted));
