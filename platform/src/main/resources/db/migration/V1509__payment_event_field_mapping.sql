-- Payment events, field mapping (patch 1020). Where in a provider's notification to read the payment status and the amount, and which status
-- words mean paid, failed or refunded. Used only to show a PROPOSED outcome to a person; nothing is applied from it. Safe to run twice.
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS status_path      VARCHAR(100);
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS amount_path      VARCHAR(100);
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS amount_in_cents  BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS paid_values      VARCHAR(200);
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS failed_values    VARCHAR(200);
ALTER TABLE payment_event_endpoints ADD COLUMN IF NOT EXISTS refund_values    VARCHAR(200);
