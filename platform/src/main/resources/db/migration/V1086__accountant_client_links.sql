-- V1086: ownership and office links between clients.
-- "Who owns this company, who are its directors, who are the trustees and beneficiaries." The holder is either another
-- client of the practice or a person who is not a client (name only: no ID number is stored here).
-- Uses ACCOUNTANT_CLIENT_READ and ACCOUNTANT_CLIENT_WRITE, so no new permissions and no change in access. Re-runnable.

CREATE TABLE IF NOT EXISTS acc_client_links (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    entity_client_id UUID NOT NULL REFERENCES acc_clients (id) ON DELETE CASCADE,
    holder_client_id UUID REFERENCES acc_clients (id) ON DELETE CASCADE,
    holder_name      VARCHAR(200),
    kind             VARCHAR(15) NOT NULL CHECK (kind IN ('SHAREHOLDER', 'DIRECTOR', 'TRUSTEE', 'BENEFICIARY', 'MEMBER', 'PARTNER')),
    percent          NUMERIC(5, 2) CHECK (percent IS NULL OR (percent > 0 AND percent <= 100)),
    notes            VARCHAR(300),
    created_by       UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((holder_client_id IS NOT NULL) <> (holder_name IS NOT NULL)),
    CHECK (holder_client_id IS NULL OR holder_client_id <> entity_client_id)
);
CREATE INDEX IF NOT EXISTS idx_acc_client_links_entity ON acc_client_links (tenant_id, entity_client_id);
CREATE INDEX IF NOT EXISTS idx_acc_client_links_holder ON acc_client_links (tenant_id, holder_client_id) WHERE holder_client_id IS NOT NULL;
