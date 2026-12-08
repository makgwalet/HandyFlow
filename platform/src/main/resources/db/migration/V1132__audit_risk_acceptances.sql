-- V1132: formal acceptance of a register risk. A risk can no longer be set to ACCEPTED by editing it. Someone asks, with a reason and a date the
-- acceptance runs until (at most a year ahead), and an approver who is not the risk owner or the person asking accepts or rejects. Approving sets
-- the risk to ACCEPTED and records who accepted it, until when and why on the risk. When the date passes, the risk goes back to OPEN.
-- Risks already ACCEPTED before this release keep their status with no expiry recorded; nothing is back-filled. Re-runnable.

ALTER TABLE audit_risks ADD COLUMN IF NOT EXISTS accepted_until DATE;
ALTER TABLE audit_risks ADD COLUMN IF NOT EXISTS accepted_by UUID;
ALTER TABLE audit_risks ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS audit_risk_acceptances (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID         NOT NULL,
    risk_id           UUID         NOT NULL REFERENCES audit_risks (id),
    reason            VARCHAR(500) NOT NULL,
    accepted_until    DATE         NOT NULL,
    requested_by      UUID,
    requested_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status            VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    decided_by        UUID,
    decided_at        TIMESTAMPTZ,
    decision_note     VARCHAR(500),
    separation_waived BOOLEAN      NOT NULL DEFAULT FALSE,
    ended_at          TIMESTAMPTZ,
    end_reason        VARCHAR(10)  CHECK (end_reason IS NULL OR end_reason IN ('EXPIRED', 'REOPENED'))
);
CREATE INDEX IF NOT EXISTS idx_audit_risk_acceptances_risk ON audit_risk_acceptances (tenant_id, risk_id, requested_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_risk_acceptances_pending ON audit_risk_acceptances (risk_id) WHERE status = 'PENDING';
