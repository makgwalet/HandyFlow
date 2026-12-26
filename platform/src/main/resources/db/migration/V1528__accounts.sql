-- V1528: accounts. An account is one person who signs in; a row of users stays what it is, that person in one company (the membership), and keeps its ID.
--
-- Rules, enforced here and not only in the code:
--   * An account exists only for an address that its owner has confirmed, so accounts.email is unique without exceptions.
--   * A membership is linked only when its own address is confirmed too and is the same address.
--   * Nothing is merged silently. Below, two memberships share an account only when they already have the same password hash. A hash is salted, so two can only be
--     equal when the person joined the second company with the password of the first and proved it then. Any other membership with that address stays on its own,
--     signs in as before, and is offered to the person in "My companies", who links it with its password.
--
-- users.password_hash stays filled and equal to accounts.password_hash for one release, so the version before this one still works on this database.
--
-- Undo:
--   DROP TRIGGER users_account_guard ON users; DROP FUNCTION users_account_guard();
--   DROP INDEX uq_users_tenant_account; DROP INDEX idx_users_account; ALTER TABLE users DROP COLUMN account_id; DROP TABLE accounts;
--   Nobody loses a password: every membership still has its own copy.

CREATE TABLE accounts (
    id                  UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    email               VARCHAR(255) NOT NULL,
    email_verified_at   TIMESTAMPTZ  NOT NULL,
    phone               VARCHAR(30),
    password_hash       VARCHAR(255) NOT NULL,
    password_changed_at TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_accounts_email UNIQUE (email),
    CONSTRAINT ck_accounts_email_plain CHECK (email = lower(btrim(email)))
);
COMMENT ON TABLE accounts IS 'A person who signs in, over all companies. Holds no tenant data and no tenant_id. Only for a confirmed address.';

ALTER TABLE users ADD COLUMN account_id UUID REFERENCES accounts (id);
CREATE INDEX idx_users_account ON users (account_id) WHERE account_id IS NOT NULL;
CREATE UNIQUE INDEX uq_users_tenant_account ON users (tenant_id, account_id) WHERE account_id IS NOT NULL;
COMMENT ON COLUMN users.account_id IS 'The person behind this membership. NULL until the address is confirmed, or while another account has the address and the person has not linked this one.';

-- One account per confirmed address. Its password is the one used last: an active membership first, then the newest session, then the oldest membership.
INSERT INTO accounts (email, email_verified_at, phone, password_hash)
SELECT DISTINCT ON (lower(btrim(u.email)))
       lower(btrim(u.email)), COALESCE(u.email_verified_at::timestamptz, now()), u.phone, u.password_hash
  FROM users u
 WHERE u.email_verified
 ORDER BY lower(btrim(u.email)), (u.status = 'ACTIVE') DESC, (SELECT max(r.created_at) FROM refresh_tokens r WHERE r.user_id = u.id) DESC NULLS LAST, u.created_at, u.id;

UPDATE users u SET account_id = a.id
  FROM accounts a
 WHERE u.email_verified AND lower(btrim(u.email)) = a.email AND u.password_hash = a.password_hash;

CREATE FUNCTION users_account_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.account_id IS NOT NULL AND (NOT NEW.email_verified OR NOT EXISTS (SELECT 1 FROM accounts a WHERE a.id = NEW.account_id AND a.email = lower(btrim(NEW.email)))) THEN
        RAISE EXCEPTION 'A membership is linked only to the account of its own confirmed address' USING ERRCODE = '23514', CONSTRAINT = 'users_account_guard';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER users_account_guard BEFORE INSERT OR UPDATE OF account_id, email, email_verified ON users FOR EACH ROW EXECUTE FUNCTION users_account_guard();
