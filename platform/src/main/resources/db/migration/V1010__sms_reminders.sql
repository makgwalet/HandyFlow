-- V1010: SMS reminders for overdue invoices. Off until a company turns it on (each SMS costs money).
CREATE TABLE IF NOT EXISTS inv_sms_settings (
    tenant_id  UUID PRIMARY KEY,
    enabled    BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS inv_sms_outbox (
    id            UUID PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    invoice_id    UUID,
    customer_id   UUID,
    kind          VARCHAR(20)  NOT NULL DEFAULT 'REMINDER',
    to_phone      VARCHAR(20)  NOT NULL,
    body          VARCHAR(320) NOT NULL,
    status        VARCHAR(10)  NOT NULL DEFAULT 'PENDING',   -- PENDING, SENT, FAILED
    attempts      INT          NOT NULL DEFAULT 0,
    last_error    VARCHAR(300),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at       TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_inv_sms_outbox_due ON inv_sms_outbox (status, next_attempt_at);
CREATE INDEX IF NOT EXISTS idx_inv_sms_outbox_tenant ON inv_sms_outbox (tenant_id, created_at DESC);
