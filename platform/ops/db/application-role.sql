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

-- Speed. For a user that row-level security holds back, PostgreSQL uses a condition inside an index only if the comparison is marked as leaking nothing.
-- Comparing a "timestamp" column with a moment that has a time zone is not marked, and that is how the application sends every moment. Without the mark, a list
-- of one month reads all months. These comparisons answer yes or no and never show a value, so the mark is right. Only a superuser may set it.
-- Run this block again after a restore on another server or a major upgrade of PostgreSQL: the mark is kept in the server, not in a backup.
DO $$
DECLARE f REGPROCEDURE; n INT := 0;
BEGIN
    FOR f IN SELECT p.oid FROM pg_proc p WHERE p.pronamespace = 'pg_catalog'::regnamespace AND NOT p.proleakproof
              AND p.proname ~ '^(timestamp_(lt|le|eq|ne|ge|gt)_timestamptz|timestamptz_(lt|le|eq|ne|ge|gt)_timestamp)$' LOOP
        EXECUTE format('ALTER FUNCTION %s LEAKPROOF', f);
        n := n + 1;
    END LOOP;
    RAISE NOTICE '% comparisons marked', n;
EXCEPTION WHEN insufficient_privilege THEN
    RAISE WARNING 'Not a superuser, so the comparisons are not marked. Everything works; lists by date are slower with row-level security. Ask the database provider.';
END $$;

SELECT rolname, rolsuper, rolbypassrls,
       (SELECT count(*) FROM pg_proc WHERE proleakproof AND proname ~ '^(timestamp_(lt|le|eq|ne|ge|gt)_timestamptz|timestamptz_(lt|le|eq|ne|ge|gt)_timestamp)$') AS fast_comparisons   -- 12
  FROM pg_roles WHERE rolname = 'handyflow_app';
