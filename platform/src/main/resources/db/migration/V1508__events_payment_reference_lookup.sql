-- Events recognises its own payment references when payment notifications are matched (patch 1019).
-- Two lookup indexes only; no data is changed. Safe to run twice.
CREATE INDEX IF NOT EXISTS idx_event_payments_provider_ref ON event_payments (tenant_id, provider_ref) WHERE provider_ref IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_event_refunds_provider_ref  ON event_refunds  (tenant_id, provider_ref) WHERE provider_ref IS NOT NULL;
