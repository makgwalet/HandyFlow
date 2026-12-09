-- Audit Practice: register of external confirmations (bank, debtor, creditor, legal, other) with replies, differences and alternative procedures.
-- Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_confirmations (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    engagement_id    UUID NOT NULL REFERENCES ap_engagements (id),
    seq              INT NOT NULL,
    conf_type        VARCHAR(10) NOT NULL CHECK (conf_type IN ('BANK', 'DEBTOR', 'CREDITOR', 'LEGAL', 'OTHER')),
    party_name       VARCHAR(200) NOT NULL,
    account_ref      VARCHAR(100),
    currency         VARCHAR(3),
    book_amount      NUMERIC(16, 2),
    step_id          UUID REFERENCES ap_programme_steps (id) ON DELETE SET NULL,
    workpaper_id     UUID REFERENCES ap_workpapers (id) ON DELETE SET NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SENT', 'REPLIED', 'NO_REPLY', 'CANCELLED')),
    sent_on          DATE,
    sent_by          UUID,
    sent_direct      BOOLEAN,
    due_on           DATE,
    replied_on       DATE,
    reply_amount     NUMERIC(16, 2),
    reply_direct     BOOLEAN,
    difference_note  TEXT,
    alternative_note TEXT,
    cancel_reason    TEXT,
    created_by       UUID NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_conf_sent CHECK (status = 'DRAFT' OR status = 'CANCELLED' OR sent_on IS NOT NULL),
    CONSTRAINT ck_ap_conf_replied CHECK (status <> 'REPLIED' OR replied_on IS NOT NULL),
    CONSTRAINT ck_ap_conf_noreply CHECK (status <> 'NO_REPLY' OR (alternative_note IS NOT NULL AND btrim(alternative_note) <> '')),
    CONSTRAINT ck_ap_conf_cancel CHECK (status <> 'CANCELLED' OR (cancel_reason IS NOT NULL AND btrim(cancel_reason) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_conf_seq ON ap_confirmations (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_conf_engagement ON ap_confirmations (tenant_id, engagement_id);
