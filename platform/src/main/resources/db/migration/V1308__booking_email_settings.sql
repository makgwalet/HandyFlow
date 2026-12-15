-- Emails to a business's customers that the owner can switch on. The no-show notice is OFF until the owner turns it on,
-- because a mistaken click on "No-show" would otherwise email a customer who did attend.
CREATE TABLE IF NOT EXISTS booking_email_settings (
    tenant_id      UUID PRIMARY KEY,
    notify_no_show BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
