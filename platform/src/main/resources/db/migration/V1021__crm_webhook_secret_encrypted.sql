-- =============================================================================
-- V1021: webhook signing secrets are encrypted at rest.
-- The encrypted form is longer than the 80 characters the plain secret needed, so the column becomes TEXT.
-- Existing secrets stay as they are until they are encrypted (a rotation does it, or the one-off job
-- CrmWebhookSecretBackfill with app.crm.encrypt-webhook-secrets=true). The application reads both forms.
-- =============================================================================
ALTER TABLE crm_webhooks ALTER COLUMN secret TYPE TEXT;
