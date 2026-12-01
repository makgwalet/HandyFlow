-- Customer list search: trigram indexes so a "contains" search on name, email and phone stays fast on large customer lists
-- (used when the list is filtered, and by the filtered export). Needs the pg_trgm extension (it ships with PostgreSQL).
-- If this database does not allow it, the indexes are skipped and search still works, only slower; the migration does not fail.
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pg_trgm;
EXCEPTION WHEN OTHERS THEN
    RAISE NOTICE 'pg_trgm is not available (%), customer search indexes skipped', SQLERRM;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_trgm') THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_customers_name_trgm ON customers USING gin (lower(name) gin_trgm_ops) WHERE deleted_at IS NULL';
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_customers_email_trgm ON customers USING gin (lower(email) gin_trgm_ops) WHERE deleted_at IS NULL AND email IS NOT NULL';
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_customers_phone_trgm ON customers USING gin (phone gin_trgm_ops) WHERE deleted_at IS NULL AND phone IS NOT NULL';
    END IF;
END $$;
