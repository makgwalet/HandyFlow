-- V1101: due-date extensions for audit action plans, with approval. An action's due date can now move only through a request that an
-- audit manager approves or rejects; each approval is counted on the action, and the date it started with is kept.
-- The third and later extension needs the head of audit (enforced in the service). Existing actions keep their dates:
-- original_due_date is filled in from the current due date and extension_count starts at 0. Re-runnable.

ALTER TABLE audit_action_plans ADD COLUMN IF NOT EXISTS original_due_date DATE;
ALTER TABLE audit_action_plans ADD COLUMN IF NOT EXISTS extension_count INTEGER NOT NULL DEFAULT 0;
UPDATE audit_action_plans SET original_due_date = due_date WHERE original_due_date IS NULL;

CREATE TABLE IF NOT EXISTS audit_action_extensions (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id               UUID         NOT NULL,
    action_plan_id          UUID         NOT NULL REFERENCES audit_action_plans (id),
    requested_by            UUID,
    requested_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    from_due_date           DATE         NOT NULL,
    requested_due_date      DATE         NOT NULL,
    reason                  VARCHAR(500) NOT NULL,
    status                  VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    requires_head_of_audit  BOOLEAN      NOT NULL DEFAULT FALSE,
    decided_by              UUID,
    decided_at              TIMESTAMPTZ,
    decision_note           VARCHAR(500),
    separation_waived       BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_audit_action_extension_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_audit_action_extension_dates CHECK (requested_due_date > from_due_date)
);
CREATE INDEX IF NOT EXISTS idx_audit_action_extensions_action ON audit_action_extensions (tenant_id, action_plan_id, requested_at DESC);
-- At most one open request per action.
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_action_extensions_pending ON audit_action_extensions (action_plan_id) WHERE status = 'PENDING';
