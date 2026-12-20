-- INS-14: private, expiring links for a broker. Only a hash of the link's secret is stored.
CREATE TABLE IF NOT EXISTS ins_broker_links (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    label           VARCHAR(150) NOT NULL,
    broker_email    VARCHAR(255),
    token_hash      CHAR(64) NOT NULL,
    can_write       BOOLEAN NOT NULL DEFAULT TRUE,
    legal_entity_id UUID,
    expires_at      TIMESTAMPTZ NOT NULL,
    revoked_at      TIMESTAMPTZ,
    created_by      UUID,
    created_name    VARCHAR(200),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at    TIMESTAMPTZ,
    use_count       INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_ins_broker_token UNIQUE (token_hash),
    CONSTRAINT ck_ins_broker_label CHECK (length(btrim(label)) > 0)
);
CREATE INDEX IF NOT EXISTS idx_ins_broker_links_tenant ON ins_broker_links (tenant_id, created_at DESC);
