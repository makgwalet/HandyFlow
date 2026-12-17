-- T6: the tax class a line was sold under (STANDARD, ZERO_RATED, EXEMPT). Empty on every earlier line: shown as "not recorded", never guessed.
ALTER TABLE pos_transaction_items ADD COLUMN IF NOT EXISTS tax_class VARCHAR(12);
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_items_tax_class') THEN
        ALTER TABLE pos_transaction_items ADD CONSTRAINT ck_pos_items_tax_class
            CHECK (tax_class IS NULL OR tax_class IN ('STANDARD', 'ZERO_RATED', 'EXEMPT'));
    END IF;
END $$;
