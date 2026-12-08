-- V1151: a recorded decision to dispose of the records of an engagement that is past retention (gap G16).
-- This records who asked for disposal and who approved it. Nothing is deleted by the software. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_disposal_decisions (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL,
    engagement_id UUID         NOT NULL REFERENCES audit_engagements (id),
    status        VARCHAR(12)  NOT NULL DEFAULT 'REQUESTED',
    reason        VARCHAR(500) NOT NULL,
    requested_by  UUID,
    requested_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by    UUID,
    decided_at    TIMESTAMPTZ,
    decision_note VARCHAR(500),
    CONSTRAINT chk_audit_disposal_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'WITHDRAWN'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_disposal_open ON audit_disposal_decisions (engagement_id) WHERE status = 'REQUESTED';
CREATE INDEX IF NOT EXISTS idx_audit_disposal_tenant ON audit_disposal_decisions (tenant_id, requested_at DESC);
