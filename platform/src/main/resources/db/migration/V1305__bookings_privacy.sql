-- Bookings and POPIA: what the business can do with a customer's personal details.

-- When a booking's personal details were removed (name, email, phone, notes). The booking itself stays, for the diary and the figures.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS anonymised_at TIMESTAMPTZ;

-- Per business: keep customer details for this many months after the appointment, then remove them. Empty means keep until asked to remove.
CREATE TABLE IF NOT EXISTS booking_privacy_settings (
    tenant_id         UUID PRIMARY KEY,
    retention_months  INTEGER CHECK (retention_months IS NULL OR retention_months BETWEEN 6 AND 120),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Who exported or removed someone's details, and when. Never edited or deleted by the application.
-- The person is shown masked (t****@x.co.za), because the point of a removal is that their details are gone.
CREATE TABLE IF NOT EXISTS booking_privacy_log (
    id         UUID         NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    tenant_id  UUID         NOT NULL,
    user_id    UUID,
    user_name  VARCHAR(200),
    action     VARCHAR(20)  NOT NULL,
    subject    VARCHAR(200),
    affected   INTEGER      NOT NULL DEFAULT 0,
    at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_booking_privacy_log_tenant_at ON booking_privacy_log (tenant_id, at DESC);
