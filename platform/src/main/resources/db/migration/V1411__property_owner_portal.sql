-- Owner portal (PR-21): a landlord who owns properties we manage can sign in to read their statements and signed leases.
-- Same shared portal sign-in as tenants. What an owner sees is decided only by a live grant here, never by the sign-in itself.
CREATE TABLE IF NOT EXISTS prop_owner_portal_grants (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    owner_id         UUID         NOT NULL REFERENCES property_owners(id),
    portal_user_id   UUID,
    invite_email     VARCHAR(255) NOT NULL,
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'REVOKED')),
    token_hash       VARCHAR(64),                 -- SHA-256 of the invite token; the token itself is never stored
    token_expires_at TIMESTAMPTZ,
    invited_by       UUID,
    invited_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    accepted_at      TIMESTAMPTZ,
    revoked_by       UUID,
    revoked_at       TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_owner_grant_token ON prop_owner_portal_grants (token_hash) WHERE token_hash IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_owner_grant_live  ON prop_owner_portal_grants (owner_id, lower(invite_email)) WHERE status <> 'REVOKED';
CREATE INDEX IF NOT EXISTS idx_owner_grant_user ON prop_owner_portal_grants (portal_user_id) WHERE status = 'ACTIVE';
