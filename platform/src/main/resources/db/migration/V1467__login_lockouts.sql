-- Temporary sign-in lockout after repeated wrong passwords (off unless handyflow.auth.lockout.max-attempts is set).
-- One small row per company and e-mail address that has had a wrong password; it is removed by a correct sign-in, and idle
-- unlocked rows are swept as new wrong passwords arrive. The e-mail is kept in lower case and is never a password or token.
CREATE TABLE IF NOT EXISTS login_lockouts (
    tenant_id         UUID         NOT NULL,
    email_key         VARCHAR(320) NOT NULL,
    failed_count      INT          NOT NULL DEFAULT 0 CHECK (failed_count >= 0),
    window_started_at TIMESTAMPTZ,
    locked_until      TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, email_key)
);
CREATE INDEX IF NOT EXISTS idx_login_lockouts_updated ON login_lockouts (updated_at);
