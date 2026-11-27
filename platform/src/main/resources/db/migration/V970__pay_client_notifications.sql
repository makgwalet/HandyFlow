-- Reminders and notices emailed to clients' portal users. One row per person per item, so nothing is ever sent twice.

CREATE TABLE IF NOT EXISTS pay_client_notifications (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    pay_client_id   UUID NOT NULL REFERENCES pay_clients(id),
    event_type      VARCHAR(20) NOT NULL,        -- RUN_AWAITING | RUN_FINALISED | INPUTS_DUE | DEADLINE_NEAR
    ref_key         VARCHAR(80) NOT NULL,        -- the run, input period or deadline (and reminder threshold)
    recipient_email VARCHAR(255) NOT NULL,
    sent_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pay_client_notifications ON pay_client_notifications (pay_client_id, event_type, ref_key, recipient_email);
CREATE INDEX IF NOT EXISTS idx_pay_client_notifications_tenant ON pay_client_notifications (tenant_id, sent_at);
