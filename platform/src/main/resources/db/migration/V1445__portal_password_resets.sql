-- CS-B5: one shared "forgot password" table for portal logins (portal_users is shared by every module's client portal).
-- The token is never stored, only its SHA-256. A link is single-use and short-lived.
CREATE TABLE IF NOT EXISTS portal_password_resets (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    portal_user_id UUID NOT NULL REFERENCES portal_users (id) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    expires_at     TIMESTAMPTZ NOT NULL,
    used_at        TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_portal_password_resets_user ON portal_password_resets (portal_user_id);
