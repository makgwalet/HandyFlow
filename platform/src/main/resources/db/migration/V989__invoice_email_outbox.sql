-- Customer emails (invoices, quotes, credit notes, receipts, reminders) are written here in the same transaction as the change that causes
-- them and sent afterwards, with retries. Before this they were sent straight away on a background thread: a rolled-back invoice could still
-- be emailed, and any failure was only a log line.
-- Statuses: PENDING (waiting to be sent or retried), SENT, FAILED (given up after 5 tries; can be retried by a person),
-- ERROR (sent from a screen, where the person was told about the failure; recorded for history, never retried).
CREATE TABLE IF NOT EXISTS inv_email_outbox (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    doc_type        VARCHAR(20),
    doc_id          UUID,
    kind            VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
    to_email        VARCHAR(254) NOT NULL,
    subject         VARCHAR(300) NOT NULL,
    body_html       TEXT,
    body_text       TEXT,
    from_name       VARCHAR(200),
    reply_to        VARCHAR(254),
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','ERROR')),
    attempts        INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_error      VARCHAR(300),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_inv_email_outbox_due ON inv_email_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_inv_email_outbox_doc ON inv_email_outbox (tenant_id, doc_type, doc_id, created_at DESC);

-- The PDF and the inline logo of a queued email. Removed once the email is sent, so sent mail does not keep documents.
CREATE TABLE IF NOT EXISTS inv_email_outbox_files (
    id           UUID PRIMARY KEY,
    outbox_id    UUID NOT NULL REFERENCES inv_email_outbox(id) ON DELETE CASCADE,
    position     INT NOT NULL,
    inline_image BOOLEAN NOT NULL DEFAULT FALSE,
    cid          VARCHAR(100),
    name         VARCHAR(255),
    content_type VARCHAR(100) NOT NULL,
    content      BYTEA NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_inv_email_outbox_files_outbox ON inv_email_outbox_files (outbox_id);
