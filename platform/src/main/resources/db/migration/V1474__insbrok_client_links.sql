-- Insurance Brokerage: a read-only private link for one client. The secret in the address is the credential (256 random bits): only its SHA-256 is stored,
-- it is never shown again after the link is made, and the link expires and can be switched off. Holds no client identity numbers or contact details.

CREATE TABLE IF NOT EXISTS insbrok_client_links (
    id           UUID          PRIMARY KEY,
    tenant_id    UUID          NOT NULL,
    client_id    UUID          NOT NULL REFERENCES insbrok_clients (id),
    label        VARCHAR(100),
    token_hash   VARCHAR(64)   NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ   NOT NULL,
    revoked_at   TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    use_count    INTEGER       NOT NULL DEFAULT 0 CHECK (use_count >= 0),
    created_by   UUID,
    created_name VARCHAR(150),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_client_links_client ON insbrok_client_links (tenant_id, client_id, created_at DESC);
