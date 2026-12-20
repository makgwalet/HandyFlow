-- Property PR-5: emails, arrears reminders, weekly digest.
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS reminders_enabled BOOLEAN      NOT NULL DEFAULT FALSE;
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS reminder_steps    VARCHAR(40)  NOT NULL DEFAULT '3,10,21';   -- days late
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS digest_enabled    BOOLEAN      NOT NULL DEFAULT TRUE;
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS notify_email      VARCHAR(200);                                -- staff alerts; the account email when empty
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS reply_to_email    VARCHAR(200);                                -- tenants reply here; the account email when empty

ALTER TABLE lease_notices ADD COLUMN IF NOT EXISTS sent_at TIMESTAMP;
ALTER TABLE lease_notices ADD COLUMN IF NOT EXISTS sent_to VARCHAR(200);

-- Every email the module sends, so staff can see what a tenant was told and the job never sends the same reminder twice.
CREATE TABLE IF NOT EXISTS lease_messages (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL,
    lease_id   UUID,
    kind       VARCHAR(20)  NOT NULL,      -- REMINDER, NOTICE, STATEMENT, DIGEST, CPA_ALERT
    ref_id     UUID,                       -- the charge, notice or lease the message is about
    step       INTEGER,
    to_email   VARCHAR(200) NOT NULL,
    subject    VARCHAR(300) NOT NULL,
    status     VARCHAR(10)  NOT NULL,      -- SENT, FAILED
    error      VARCHAR(300),
    created_at TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_lease_msg_status CHECK (status IN ('SENT','FAILED'))
);
CREATE INDEX IF NOT EXISTS ix_lease_msg_lease ON lease_messages (lease_id, created_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uq_lease_msg_once ON lease_messages (kind, ref_id, step)
    WHERE status = 'SENT' AND kind IN ('REMINDER','CPA_ALERT');
