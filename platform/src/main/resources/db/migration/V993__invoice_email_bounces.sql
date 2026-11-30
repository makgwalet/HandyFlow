-- Addresses that customer mail could not be delivered to. HARD (the address does not exist) and COMPLAINT (the person marked it as spam)
-- stop automatic mail to that address; SOFT (mailbox full, temporary) is only recorded. One row per address: the latest word on it.
CREATE TABLE IF NOT EXISTS inv_email_bounces (
    tenant_id   UUID NOT NULL,
    email_lower VARCHAR(254) NOT NULL,
    kind        VARCHAR(10) NOT NULL CHECK (kind IN ('HARD','SOFT','COMPLAINT')),
    reason      VARCHAR(300),
    source      VARCHAR(10) NOT NULL DEFAULT 'STAFF' CHECK (source IN ('STAFF','PROVIDER')),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reported_by UUID,
    PRIMARY KEY (tenant_id, email_lower)
);

-- The email that bounced, so the invoice's email list can say so.
ALTER TABLE inv_email_outbox ADD COLUMN IF NOT EXISTS bounced_at TIMESTAMPTZ;
ALTER TABLE inv_email_outbox ADD COLUMN IF NOT EXISTS bounce_reason VARCHAR(300);
