-- V1152: time an auditor spent on an engagement, so planned days can be compared with days actually worked (gap G12).
-- Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_time_entries (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL,
    engagement_id UUID          NOT NULL REFERENCES audit_engagements (id),
    user_id       UUID          NOT NULL,
    work_date     DATE          NOT NULL,
    hours         NUMERIC(4, 2) NOT NULL CHECK (hours > 0 AND hours <= 24),
    note          VARCHAR(300),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_time_engagement ON audit_time_entries (tenant_id, engagement_id, work_date);
CREATE INDEX IF NOT EXISTS idx_audit_time_user ON audit_time_entries (tenant_id, user_id, work_date);
