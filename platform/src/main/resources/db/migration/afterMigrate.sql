-- Runs after every migration run, also when there was nothing to migrate.
-- A table made by a later migration gets its row-level security here, and the application's own database user may use it.
DO $$ BEGIN
    IF to_regprocedure('hf_rls_apply_all()') IS NULL THEN RETURN; END IF;   -- a database that is still before V1534
    PERFORM hf_rls_apply_all();
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'handyflow_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO handyflow_app;
        GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO handyflow_app;
        REVOKE INSERT, UPDATE, DELETE ON hf_rls_modules, hf_rls_tables, hf_rls_config, flyway_schema_history FROM handyflow_app;
    END IF;
END $$;
