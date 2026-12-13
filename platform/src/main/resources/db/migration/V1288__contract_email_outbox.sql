-- Contract emails (signing requests, reminders, codes, signed copies, notices) are queued here and sent with retries, so a mail server that
-- is down for an hour does not lose a signing request. Before this they were sent once, on a background thread, and a failure was only a log line.
-- Statuses: PENDING (waiting to be sent or tried again), SENT, FAILED (given up after 5 tries; a person can try it again).
-- Sent emails keep no body and no files, only who, what subject and when.
CREATE TABLE IF NOT EXISTS contract_email_outbox (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    contract_id     UUID,
    to_email        VARCHAR(254) NOT NULL,
    subject         VARCHAR(300) NOT NULL,
    body_html       TEXT,
    body_text       TEXT,
    from_name       VARCHAR(200),
    reply_to        VARCHAR(254),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED')),
    attempts        INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_error      VARCHAR(300),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_contract_email_outbox_due ON contract_email_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_contract_email_outbox_contract ON contract_email_outbox (tenant_id, contract_id, created_at DESC);

CREATE TABLE IF NOT EXISTS contract_email_outbox_files (
    id           UUID PRIMARY KEY,
    outbox_id    UUID NOT NULL REFERENCES contract_email_outbox(id) ON DELETE CASCADE,
    position     INT NOT NULL,
    inline_image BOOLEAN NOT NULL DEFAULT FALSE,
    cid          VARCHAR(100),
    name         VARCHAR(255),
    content_type VARCHAR(100) NOT NULL,
    content      BYTEA NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_contract_email_outbox_files_outbox ON contract_email_outbox_files (outbox_id);
