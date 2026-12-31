-- Client portals: a new password ends every sign-in that was made with the old one.
-- Tokens issued before this moment are refused. NULL (every existing login) means "never changed", so nobody is signed out by this migration.
-- Rollback: ALTER TABLE portal_users DROP COLUMN IF EXISTS password_changed_at;
ALTER TABLE portal_users ADD COLUMN IF NOT EXISTS password_changed_at TIMESTAMPTZ;
