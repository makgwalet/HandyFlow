-- V1090: where each client is in the life of the engagement, with the history of every move.
--
-- Stages: ONBOARDING, ACTIVE, PAUSED, OFFBOARDING, CLOSED. A client with no row here is ACTIVE (or CLOSED if it was
-- already deactivated), so nothing changes for existing clients. Moving a client to CLOSED deactivates it; moving it
-- back to ACTIVE reactivates it. A move that fails a readiness check can be overridden only by someone holding
-- ACCOUNTANT_SIGNOFF, with a reason, and the override is recorded. No new permission: changes use ACCOUNTANT_CLIENT_WRITE.
-- Re-runnable.

CREATE TABLE IF NOT EXISTS acc_client_lifecycle (
    client_id  UUID PRIMARY KEY REFERENCES acc_clients (id),
    tenant_id  UUID NOT NULL,
    stage      VARCHAR(12) NOT NULL CHECK (stage IN ('ONBOARDING', 'ACTIVE', 'PAUSED', 'OFFBOARDING', 'CLOSED')),
    since      TIMESTAMPTZ NOT NULL DEFAULT now(),
    reason     VARCHAR(500),
    changed_by UUID
);
CREATE INDEX IF NOT EXISTS idx_acc_client_lifecycle_stage ON acc_client_lifecycle (tenant_id, stage);

CREATE TABLE IF NOT EXISTS acc_client_lifecycle_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    client_id   UUID NOT NULL REFERENCES acc_clients (id),
    from_stage  VARCHAR(12) NOT NULL,
    to_stage    VARCHAR(12) NOT NULL,
    reason      VARCHAR(500),
    overridden  BOOLEAN NOT NULL DEFAULT false,
    blockers    VARCHAR(1000),
    changed_by  UUID,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_client_lifecycle_events_client ON acc_client_lifecycle_events (client_id, changed_at);
