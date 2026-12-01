-- =============================================================================
-- V1019: optimistic locking for the CRM records that several people edit.
-- Opportunities, webhooks, workflows and campaigns get a version counter. A save that
-- started from an old copy now fails with a conflict (409) instead of silently overwriting
-- the newer change. Existing rows start at 0; nothing else changes.
-- =============================================================================
ALTER TABLE crm_opportunities ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE crm_webhooks      ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE crm_workflows     ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE crm_campaigns     ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
