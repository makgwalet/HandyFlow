-- V1128: second-person approval for risk overrides. Once an audit area is in an approved or active annual plan, its risk level can no longer be
-- changed directly: someone asks for the change with a reason, and a different approver accepts or rejects it. The approver is recorded on the
-- risk assessment as before (override_approved_by). A one-person team can approve its own request with a recorded reason (separation_waived).
-- Re-runnable. Nothing is back-filled; requests start from this release.

CREATE TABLE IF NOT EXISTS audit_risk_override_requests (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    risk_assessment_id  UUID         NOT NULL REFERENCES audit_risk_assessments (id),
    from_risk           VARCHAR(10)  NOT NULL,
    requested_risk      VARCHAR(10)  NOT NULL,
    reason              VARCHAR(500) NOT NULL,
    requested_by        UUID,
    requested_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status              VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    decided_by          UUID,
    decided_at          TIMESTAMPTZ,
    decision_note       VARCHAR(500),
    separation_waived   BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_audit_risk_override_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_audit_risk_override_levels CHECK (from_risk IN ('LOW','MEDIUM','HIGH','CRITICAL') AND requested_risk IN ('LOW','MEDIUM','HIGH','CRITICAL')
                                                    AND from_risk <> requested_risk)
);
CREATE INDEX IF NOT EXISTS idx_audit_risk_override_requests_risk ON audit_risk_override_requests (tenant_id, risk_assessment_id, requested_at DESC);
-- At most one open request per assessment.
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_risk_override_requests_pending ON audit_risk_override_requests (risk_assessment_id) WHERE status = 'PENDING';
