-- Catalogue search: trigram indexes so a "contains" search on name, SKU and brand stays fast on large catalogues.
-- Needs the pg_trgm extension (it ships with PostgreSQL). If this database does not allow it, the indexes are skipped and
-- search still works, only slower; the migration does not fail.
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pg_trgm;
EXCEPTION WHEN OTHERS THEN
    RAISE NOTICE 'pg_trgm is not available (%), catalogue search indexes skipped', SQLERRM;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_trgm') THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_catalogue_items_name_trgm ON catalogue_items USING gin (lower(name) gin_trgm_ops) WHERE deleted_at IS NULL';
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_catalogue_items_sku_trgm ON catalogue_items USING gin (lower(sku) gin_trgm_ops) WHERE deleted_at IS NULL AND sku IS NOT NULL';
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_catalogue_items_brand_trgm ON catalogue_items USING gin (lower(brand) gin_trgm_ops) WHERE deleted_at IS NULL AND brand IS NOT NULL';
    END IF;
END $$;
