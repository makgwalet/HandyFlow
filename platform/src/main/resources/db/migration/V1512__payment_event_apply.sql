-- V1512: applying a matched payment notification (patch 1024). Owner decision (26 Dec 2026): one person with a new right confirms; the first version only
-- marks a waiting ticket payment as paid; a refund or reversal is never applied by HandyFlow. Applying is OFF until
-- handyflow.payment-events.apply-enabled is switched on, and it also needs a provider check for that provider (none exists yet).
-- Records who applied an event, when, and what the owning module answered. Safe to run twice.

ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS applied_by UUID;
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS applied_at TIMESTAMPTZ;
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS apply_outcome VARCHAR(40);
ALTER TABLE payment_events DROP CONSTRAINT IF EXISTS chk_pev_applied;
ALTER TABLE payment_events ADD CONSTRAINT chk_pev_applied CHECK (
    (applied_by IS NULL AND applied_at IS NULL AND apply_outcome IS NULL)
    OR (applied_by IS NOT NULL AND applied_at IS NOT NULL AND apply_outcome IS NOT NULL AND handling = 'DONE' AND matched_module IS NOT NULL));

-- The guard of V1510, plus: once an event has been applied, who, when and the outcome can never change.
CREATE OR REPLACE FUNCTION payment_events_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A received payment event cannot be deleted.' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.endpoint_id IS DISTINCT FROM OLD.endpoint_id
       OR NEW.provider IS DISTINCT FROM OLD.provider OR NEW.provider_event_id IS DISTINCT FROM OLD.provider_event_id
       OR NEW.event_type IS DISTINCT FROM OLD.event_type OR NEW.payment_reference IS DISTINCT FROM OLD.payment_reference
       OR NEW.body_sha256 IS DISTINCT FROM OLD.body_sha256 OR NEW.received_at IS DISTINCT FROM OLD.received_at THEN
        RAISE EXCEPTION 'A received payment event cannot be changed; only how it was handled can.' USING ERRCODE = '23514';
    END IF;
    IF OLD.applied_at IS NOT NULL AND (NEW.applied_by IS DISTINCT FROM OLD.applied_by OR NEW.applied_at IS DISTINCT FROM OLD.applied_at
       OR NEW.apply_outcome IS DISTINCT FROM OLD.apply_outcome) THEN
        RAISE EXCEPTION 'An applied payment event cannot be changed.' USING ERRCODE = '23514';
    END IF;
    IF NEW.redacted_body IS DISTINCT FROM OLD.redacted_body OR NEW.body_cleared_at IS DISTINCT FROM OLD.body_cleared_at THEN
        -- the one allowed change: the body text goes, once, from a closed event, and the time is recorded
        IF NOT (OLD.redacted_body IS NOT NULL AND NEW.redacted_body IS NULL AND OLD.body_cleared_at IS NULL AND NEW.body_cleared_at IS NOT NULL
                AND OLD.handling IN ('DONE', 'IGNORED') AND NEW.handling = OLD.handling) THEN
            RAISE EXCEPTION 'A received payment event cannot be changed; only how it was handled can.' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'PAYMENT_EVENTS_APPLY', 'Confirm and apply a matched payment notification: marks the waiting ticket payment as paid')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'platform', resource = 'payment-events-apply', verb = 'MANAGE', sensitivity = 'FINANCIAL', requires_second_person = false, grantable_by = 'MODULE_ADMIN'
 WHERE name = 'PAYMENT_EVENTS_APPLY';

WITH wanted AS (
    SELECT r.id AS role_id, p.id AS permission_id FROM roles r CROSS JOIN permissions p
     WHERE r.name = 'ADMIN' AND p.name = 'PAYMENT_EVENTS_APPLY'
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
