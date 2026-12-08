-- V1136: retention and legal hold on audit records (gap G16).
-- 1. audit_retention_settings: how many years audit records are kept after an engagement ends (default 7 when a company has no row).
-- 2. audit_legal_holds: a hold on one engagement, or on every engagement when engagement_id is empty. While a hold is active, workpaper files of
--    the held engagement(s) cannot be deleted, and the engagement is never listed as eligible for disposal. A hold is released with a reason;
--    the row is kept. Nothing is deleted by this migration, and no disposal job exists.
-- Re-runnable.

CREATE TABLE IF NOT EXISTS audit_retention_settings (
    tenant_id       UUID PRIMARY KEY,
    retention_years INTEGER     NOT NULL CHECK (retention_years BETWEEN 1 AND 30),
    updated_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS audit_legal_holds (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    engagement_id  UUID         REFERENCES audit_engagements (id),
    reason         VARCHAR(500) NOT NULL,
    placed_by      UUID,
    placed_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    released_by    UUID,
    released_at    TIMESTAMPTZ,
    release_reason VARCHAR(500),
    CONSTRAINT chk_audit_legal_hold_release CHECK ((released_at IS NULL) = (release_reason IS NULL))
);
CREATE INDEX IF NOT EXISTS idx_audit_legal_holds ON audit_legal_holds (tenant_id, engagement_id) WHERE released_at IS NULL;
