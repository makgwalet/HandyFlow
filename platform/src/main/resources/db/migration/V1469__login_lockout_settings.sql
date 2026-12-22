-- A company's own sign-in pause numbers (identity loose end). With no row the server's own setting applies (off unless the owner set it).
-- Attempts of 0 means this company has switched the pause off. Only numbers and reasons are held here.
-- Every change is kept with who and why and can never be edited or deleted.

CREATE TABLE IF NOT EXISTS login_lockout_settings (
    tenant_id    UUID         PRIMARY KEY REFERENCES tenants(id),
    max_attempts INT          NOT NULL CHECK (max_attempts = 0 OR (max_attempts >= 3 AND max_attempts <= 50)),
    minutes      INT          NOT NULL CHECK (minutes >= 1 AND minutes <= 1440),
    set_by       UUID,
    set_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS login_lockout_settings_history (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants(id),
    action        VARCHAR(10)  NOT NULL CHECK (action IN ('SET','DEFAULTS')),
    old_attempts  INT,
    old_minutes   INT,
    new_attempts  INT,
    new_minutes   INT,
    reason        TEXT         NOT NULL CHECK (length(btrim(reason)) >= 5),
    changed_by    UUID,
    changed_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_login_lockout_settings_history ON login_lockout_settings_history (tenant_id, changed_at);

CREATE OR REPLACE FUNCTION login_lockout_settings_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The sign-in pause settings history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_login_lockout_settings_history_locked ON login_lockout_settings_history;
CREATE TRIGGER trg_login_lockout_settings_history_locked BEFORE UPDATE OR DELETE ON login_lockout_settings_history
    FOR EACH ROW EXECUTE FUNCTION login_lockout_settings_history_locked();
