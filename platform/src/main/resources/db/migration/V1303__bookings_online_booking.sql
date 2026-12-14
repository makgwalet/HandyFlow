-- Online booking (BK-5): a public page where a business's customers book themselves.

-- One row per business. Off until the owner turns it on. New online bookings wait for approval unless the owner switches that off.
CREATE TABLE IF NOT EXISTS booking_online_settings (
    tenant_id            UUID PRIMARY KEY,
    enabled              BOOLEAN      NOT NULL DEFAULT FALSE,
    require_approval     BOOLEAN      NOT NULL DEFAULT TRUE,
    cancel_cutoff_hours  INTEGER      NOT NULL DEFAULT 24 CHECK (cancel_cutoff_hours BETWEEN 0 AND 720),
    intro_text           VARCHAR(500),
    policy_text          VARCHAR(1000),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Where a booking came from, when the customer agreed to the privacy wording, and the private key of their manage link.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS source       VARCHAR(10) NOT NULL DEFAULT 'STAFF';
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS consent_at   TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS manage_token VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS uq_bookings_manage_token ON bookings (manage_token) WHERE manage_token IS NOT NULL;
