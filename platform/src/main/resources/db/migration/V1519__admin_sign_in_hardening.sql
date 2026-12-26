-- V1519: admin portal sign-in (audit findings C1, C2, H7, H8). See docs/platform/ADMIN_SIGN_IN.md.
--
-- 1. Two new columns on admin_users. Both are additions; nobody is asked to change a password by this migration.
-- 2. The administrator that V42 seeded is disabled, but only while it still has the hash published in V42. If its password was changed it is
--    left alone. V42 itself is not edited. The row is kept because the audit trail and old sessions point at it.
--
-- After this runs on a new database there is no active admin. The first one is created at start-up from ADMIN_BOOTSTRAP_EMAIL and
-- ADMIN_BOOTSTRAP_PASSWORD (AdminBootstrap).
--
-- ROLLBACK (by hand, after going back to the earlier server version):
--   ALTER TABLE admin_users DROP COLUMN IF EXISTS password_changed_at, DROP COLUMN IF EXISTS must_change_password;
--   DELETE FROM flyway_schema_history WHERE version = '1519';
--   Leave the seeded account disabled. Only if there is truly no other way in, and with a NEW password hash:
--   UPDATE admin_users SET active = true, password_hash = '<new bcrypt hash>' WHERE email = 'superadmin@handyflow.co.za';

ALTER TABLE admin_users
    ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS password_changed_at  TIMESTAMP;

WITH disabled AS (
    UPDATE admin_users
       SET active = false, updated_at = NOW()
     WHERE email = 'superadmin@handyflow.co.za'
       AND password_hash = '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/LewdBpj6SvBq3rBqe'
       AND active
    RETURNING id, email, full_name
)
INSERT INTO admin_audit_log (admin_user_id, admin_email, action, target_type, target_id, target_name, details)
SELECT id, email, 'SEEDED_ADMIN_DISABLED', 'ADMIN_USER', id::text, full_name, '{"by":"migration V1519"}'::jsonb
  FROM disabled;
