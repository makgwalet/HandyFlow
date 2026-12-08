-- ACCT-09: portal "forgot password" (one-time, short-lived, stored as a hash).
CREATE TABLE IF NOT EXISTS acc_portal_password_resets (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    portal_user_id UUID NOT NULL REFERENCES portal_users (id) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    expires_at     TIMESTAMPTZ NOT NULL,
    used_at        TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_portal_resets_user ON acc_portal_password_resets (portal_user_id);

-- ACCT-10: a link that has history (a FICA person check) is ended, not deleted.
ALTER TABLE acc_client_links ADD COLUMN IF NOT EXISTS ended_on DATE;
ALTER TABLE acc_client_links ADD COLUMN IF NOT EXISTS ended_by UUID;

-- ACCT-10: who uploaded, downloaded, verified or deleted a FICA document (the document row itself can be deleted).
CREATE TABLE IF NOT EXISTS acc_fica_document_events (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    client_id  UUID NOT NULL,
    doc_id     UUID NOT NULL,
    action     VARCHAR(12) NOT NULL CHECK (action IN ('UPLOADED', 'DOWNLOADED', 'VERIFIED', 'DELETED')),
    file_name  VARCHAR(300),
    doc_type   VARCHAR(40),
    actor_id   UUID,
    actor_type VARCHAR(12) NOT NULL DEFAULT 'STAFF' CHECK (actor_type IN ('STAFF', 'PORTAL_USER')),
    at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_fica_doc_events ON acc_fica_document_events (tenant_id, client_id, at DESC);
