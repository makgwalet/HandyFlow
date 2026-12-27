-- The database user the application signs in with. Run once in the handyflow database, as the present user (handyflow), in any SQL editor or psql.
-- 1. Put a long password in the ALTER ROLE line below. Do not save it in Git.
-- 2. Run the whole file.
-- 3. Give the application these settings and restart it:
--        DB_USER=handyflow_app        DB_PASSWORD=<the password below>
--        DB_OWNER=handyflow           DB_OWNER_PASSWORD=<the password of the present user>
--
-- Going back: remove the four settings and restart. The present user keeps every right it has.
--
-- Why: the user that Docker creates is a superuser, and PostgreSQL never holds a superuser back. With that user row-level security protects nothing.
BEGIN;
CREATE ROLE handyflow_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
ALTER ROLE handyflow_app PASSWORD 'PUT-A-LONG-PASSWORD-HERE';
GRANT USAGE ON SCHEMA public TO handyflow_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO handyflow_app;
GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO handyflow_app;
-- Tables that later migrations make. db/migration/afterMigrate.sql does the same after each run.
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO handyflow_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO handyflow_app;
-- The application may read how it is held back, not change it.
REVOKE INSERT, UPDATE, DELETE ON hf_rls_modules, hf_rls_tables, hf_rls_config, flyway_schema_history FROM handyflow_app;
REVOKE EXECUTE ON FUNCTION hf_rls_set_mode(TEXT, TEXT, BOOLEAN), hf_rls_apply_all(), hf_rls_put(TEXT) FROM PUBLIC;
COMMIT;
SELECT rolname, rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'handyflow_app';
