-- V1506: payment-event endpoints, second-person approval (patch 1016). A new endpoint, and a replacement signing secret, takes effect only when a second
-- person approves it; the person who asked cannot. Endpoints that are already active stay active. Revoking stays immediate.
-- The new secret waits (encrypted) in pending_secret_enc until approved. Safe to run twice.

ALTER TABLE payment_event_endpoints ALTER COLUMN status TYPE VARCHAR(20);
ALTER TABLE payment_event_endpoints DROP CONSTRAINT IF EXISTS payment_event_endpoints_status_check;
ALTER TABLE payment_event_endpoints ADD CONSTRAINT payment_event_endpoints_status_check CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'REVOKED'));
ALTER TABLE payment_event_endpoints DROP CONSTRAINT IF EXISTS chk_pee_revoked;
ALTER TABLE payment_event_endpoints ADD CONSTRAINT chk_pee_revoked CHECK (status <> 'REVOKED' OR revoked_at IS NOT NULL);
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS approved_by UUID;
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS approved_at TIMESTAMPTZ;
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS pending_secret_enc TEXT;
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS rotation_requested_by UUID;
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS rotation_requested_at TIMESTAMPTZ;
ALTER TABLE payment_event_endpoints DROP CONSTRAINT IF EXISTS chk_pee_pending_pair;
ALTER TABLE payment_event_endpoints ADD CONSTRAINT chk_pee_pending_pair CHECK ((pending_secret_enc IS NULL) = (rotation_requested_by IS NULL));
ALTER TABLE payment_event_endpoints DROP CONSTRAINT IF EXISTS chk_pee_second_person;
ALTER TABLE payment_event_endpoints ADD CONSTRAINT chk_pee_second_person CHECK (approved_by IS NULL OR approved_by IS DISTINCT FROM created_by);

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'PAYMENT_EVENTS_APPROVE', 'Approve a new payment notification endpoint or a new signing secret that someone else asked for')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'platform', resource = 'payment-events', verb = 'APPROVE', sensitivity = 'SENSITIVE', requires_second_person = true, grantable_by = 'MODULE_ADMIN'
 WHERE name = 'PAYMENT_EVENTS_APPROVE';

WITH wanted AS (
    SELECT r.id AS role_id, p.id AS permission_id FROM roles r CROSS JOIN permissions p
     WHERE r.name = 'ADMIN' AND p.name = 'PAYMENT_EVENTS_APPROVE'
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
