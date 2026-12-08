-- V1141: optional soft limits for the usage meters (gap G17, first part).
-- A soft limit only changes how a meter is shown (near, over); nothing is blocked. No row means no limit. Tiers and enforcement are a commercial decision not made here.
-- Re-runnable.
CREATE TABLE IF NOT EXISTS audit_usage_limits (
    tenant_id  UUID        NOT NULL,
    meter      VARCHAR(30) NOT NULL CHECK (meter IN ('ENGAGEMENTS_ACTIVE', 'AUDITORS', 'WORKPAPER_MB', 'FINDINGS_OPEN')),
    soft_limit INTEGER     NOT NULL CHECK (soft_limit BETWEEN 1 AND 1000000),
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, meter)
);
