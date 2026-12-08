-- V1134: company-level switch for engagement scoping (gap G9). Off unless a row says on, so nothing changes until someone turns it on.
-- When on, a person without AUDIT_ADMIN or AUDIT_HEAD_APPROVE sees only engagements they are assigned to or created.
CREATE TABLE IF NOT EXISTS audit_access_settings (
    tenant_id          UUID PRIMARY KEY,
    engagement_scoping BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
