-- Platform API keys, part 1 (owner decision 0800, 23 Dec 2026). A key is an integration credential, never a user password.
-- Part 1 stores keys and their history and lets administrators create, approve, rotate and revoke them. Nothing here lets a key sign in or call
-- any endpoint yet, and the existing Security, telematics and CRM keys are untouched.
--
-- platform_api_keys: only the public key id and a SHA-256 hash of the 256-bit secret are stored (the secret is shown once at creation). A key
-- holds an explicit permission list (no wildcard). A high-risk key must expire, and is usable only once someone other than its creator approves it.
-- The credential fields cannot change after creation; only status, approval, revocation and last use move.
-- platform_api_key_events: append-only history (no secrets). Safe to run twice.

CREATE TABLE IF NOT EXISTS platform_api_keys (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants(id),
    name          VARCHAR(80)  NOT NULL CHECK (length(btrim(name)) >= 3),
    integration   VARCHAR(60)  NOT NULL CHECK (integration ~ '^[a-z][a-z0-9-]{1,59}$'),
    environment   VARCHAR(4)   NOT NULL CHECK (environment IN ('LIVE','TEST')),
    key_id        VARCHAR(8)   NOT NULL UNIQUE CHECK (key_id ~ '^[a-z0-9]{8}$'),
    secret_hash   CHAR(64)     NOT NULL CHECK (secret_hash ~ '^[0-9a-f]{64}$'),
    permissions   TEXT[]       NOT NULL CHECK (cardinality(permissions) BETWEEN 1 AND 50 AND NOT ('*' = ANY(permissions))),
    high_risk     BOOLEAN      NOT NULL,
    status        VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING_APPROVAL','ACTIVE','REVOKED')),
    expires_at    TIMESTAMPTZ,
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    approved_by   UUID,
    approved_at   TIMESTAMPTZ,
    revoked_by    UUID,
    revoked_at    TIMESTAMPTZ,
    revoke_reason VARCHAR(300),
    last_used_at  TIMESTAMPTZ,
    rotated_from  UUID,
    CONSTRAINT chk_pak_high_risk_expires  CHECK (NOT high_risk OR expires_at IS NOT NULL),
    CONSTRAINT chk_pak_second_person      CHECK (approved_by IS NULL OR approved_by <> created_by),
    CONSTRAINT chk_pak_high_risk_approved CHECK (NOT (high_risk AND status = 'ACTIVE') OR approved_by IS NOT NULL),
    CONSTRAINT chk_pak_revoked            CHECK (status <> 'REVOKED' OR (revoked_at IS NOT NULL AND revoked_by IS NOT NULL AND length(btrim(coalesce(revoke_reason, ''))) >= 5))
);
CREATE INDEX IF NOT EXISTS idx_pak_tenant ON platform_api_keys (tenant_id, created_at DESC);

CREATE OR REPLACE FUNCTION platform_api_keys_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'An API key cannot be deleted; revoke it.' USING ERRCODE = '23514';
    END IF;
    IF NEW.id <> OLD.id OR NEW.tenant_id <> OLD.tenant_id OR NEW.key_id <> OLD.key_id OR NEW.secret_hash <> OLD.secret_hash
       OR NEW.permissions <> OLD.permissions OR NEW.high_risk <> OLD.high_risk OR NEW.environment <> OLD.environment
       OR NEW.integration <> OLD.integration OR NEW.created_by <> OLD.created_by OR NEW.created_at <> OLD.created_at
       OR NEW.expires_at IS DISTINCT FROM OLD.expires_at OR NEW.rotated_from IS DISTINCT FROM OLD.rotated_from THEN
        RAISE EXCEPTION 'An API key''s credential, permissions and expiry cannot be changed; create a new key.' USING ERRCODE = '23514';
    END IF;
    IF OLD.status = 'REVOKED' AND NEW.status <> 'REVOKED' THEN
        RAISE EXCEPTION 'A revoked API key cannot be brought back.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_platform_api_keys_guard ON platform_api_keys;
CREATE TRIGGER trg_platform_api_keys_guard BEFORE UPDATE OR DELETE ON platform_api_keys FOR EACH ROW EXECUTE FUNCTION platform_api_keys_guard();

CREATE TABLE IF NOT EXISTS platform_api_key_events (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL REFERENCES tenants(id),
    key_id     UUID         NOT NULL REFERENCES platform_api_keys(id),
    event      VARCHAR(16)  NOT NULL CHECK (event IN ('CREATED','APPROVED','ROTATED','REVOKED')),
    actor_id   UUID,
    detail     TEXT,
    at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_pake_key ON platform_api_key_events (tenant_id, key_id, at);

CREATE OR REPLACE FUNCTION platform_api_key_events_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The API key history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_platform_api_key_events_locked ON platform_api_key_events;
CREATE TRIGGER trg_platform_api_key_events_locked BEFORE UPDATE OR DELETE ON platform_api_key_events FOR EACH ROW EXECUTE FUNCTION platform_api_key_events_locked();

-- Two rights. Both go to company ADMIN roles only; a person can never approve a key they created (checked in the code and the table).
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'PLATFORM_API_KEYS_MANAGE',  'Create, rotate and revoke integration API keys'),
    (gen_random_uuid(), 'PLATFORM_API_KEYS_APPROVE', 'Approve a high-risk integration API key created by someone else')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = 'platform', resource = v.resource, verb = v.verb, sensitivity = 'SENSITIVE', requires_second_person = v.second, grantable_by = 'MODULE_ADMIN'
  FROM (VALUES ('PLATFORM_API_KEYS_MANAGE', 'api-keys', 'MANAGE', false), ('PLATFORM_API_KEYS_APPROVE', 'api-keys', 'APPROVE', true)) AS v(name, resource, verb, second)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
 WHERE r.name = 'ADMIN' AND p.name IN ('PLATFORM_API_KEYS_MANAGE', 'PLATFORM_API_KEYS_APPROVE')
ON CONFLICT DO NOTHING;
