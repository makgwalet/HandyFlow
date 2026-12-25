-- V1502: platform API keys, part 2 (owner decision 0800, patch 1007): the access history. One row each time a known key is presented, whether it
-- was let in or refused and why, with the method and the path (no query string; the key itself is never written here). Append-only.
-- Nothing writes here until an administrator switches key authentication on (handyflow.api-keys.enabled, off by default). Safe to run twice.

CREATE TABLE IF NOT EXISTS platform_api_key_access (
    id         BIGSERIAL    PRIMARY KEY,
    tenant_id  UUID         NOT NULL REFERENCES tenants(id),
    key_id     UUID         NOT NULL REFERENCES platform_api_keys(id),
    at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    method     VARCHAR(8)   NOT NULL,
    path       VARCHAR(300) NOT NULL,
    outcome    VARCHAR(24)  NOT NULL CHECK (outcome IN ('OK','WRONG_SECRET','NOT_ACTIVE','WRONG_ENVIRONMENT','HARD_LIMIT','NOT_REGISTERED','COMPANY_READ_ONLY','COMPANY_BLOCKED')),
    remote_ip  VARCHAR(45)
);
CREATE INDEX IF NOT EXISTS idx_pakacc_key ON platform_api_key_access (tenant_id, key_id, at DESC);

CREATE OR REPLACE FUNCTION platform_api_key_access_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The API key access history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_platform_api_key_access_locked ON platform_api_key_access;
CREATE TRIGGER trg_platform_api_key_access_locked BEFORE UPDATE OR DELETE ON platform_api_key_access FOR EACH ROW EXECUTE FUNCTION platform_api_key_access_locked();
