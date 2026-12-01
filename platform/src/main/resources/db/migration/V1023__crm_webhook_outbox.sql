-- V1023: a saved queue for outgoing CRM webhooks. Until now a message waited in the server's memory, so a restart or a burst lost it.
-- Now each message is a row: it is written when the change commits, sent by a worker (with a short lease so two servers never send the same one),
-- retried when the receiver is busy or down, and kept for 30 days so a failed one can be sent again.
CREATE TABLE crm_webhook_outbox (
    id               UUID PRIMARY KEY,                       -- also the X-HandyFlow-Delivery id, the same for every attempt and every resend
    tenant_id        UUID         NOT NULL,
    webhook_id       UUID         NOT NULL REFERENCES crm_webhooks (id),
    event            VARCHAR(30)  NOT NULL,
    payload          TEXT         NOT NULL,                  -- the JSON body that is signed and sent (holds the customer's name, email and phone)
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_status_code INTEGER,
    last_detail      VARCHAR(300),
    last_attempt_at  TIMESTAMPTZ,
    delivered_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_crm_webhook_outbox_status CHECK (status IN ('PENDING', 'RETRY', 'DELIVERED', 'DEAD'))
);
-- the worker looks for what is due
CREATE INDEX idx_crm_webhook_outbox_due ON crm_webhook_outbox (next_attempt_at) WHERE status IN ('PENDING', 'RETRY');
-- the screen lists a tenant's failed messages
CREATE INDEX idx_crm_webhook_outbox_tenant ON crm_webhook_outbox (tenant_id, created_at DESC);
CREATE INDEX idx_crm_webhook_outbox_hook ON crm_webhook_outbox (webhook_id);
