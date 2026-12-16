-- POS phase 1B-1c. Re-runnable. Every tenant stays on POS's own stock; nothing here switches anyone.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS stock_source VARCHAR(12) NOT NULL DEFAULT 'POS';
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS allow_negative_stock BOOLEAN NOT NULL DEFAULT FALSE;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_settings_stock_source') THEN
        ALTER TABLE pos_settings ADD CONSTRAINT ck_pos_settings_stock_source CHECK (stock_source IN ('POS', 'SUPPLYCHAIN'));
    END IF;
END $$;
