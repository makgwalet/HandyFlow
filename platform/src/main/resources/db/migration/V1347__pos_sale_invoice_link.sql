-- A2: where a sale on account is linked to its invoice. Re-runnable. Nothing reads these yet and nothing writes them yet (A3 does).
-- Old sales keep NULL ("no link recorded"); nothing is guessed for them. POS stores no balance, only the link.
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS invoice_id     UUID;
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS invoice_number VARCHAR(50);
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS invoice_state  VARCHAR(12);
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_transactions_invoice_state') THEN
        ALTER TABLE pos_transactions ADD CONSTRAINT ck_pos_transactions_invoice_state
            CHECK (invoice_state IS NULL OR invoice_state IN ('NONE', 'CLAIMED', 'CREATED', 'FAILED', 'NOT_LINKED'));
    END IF;
    -- An invoice number or id only goes with a created invoice.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_transactions_invoice_link') THEN
        ALTER TABLE pos_transactions ADD CONSTRAINT ck_pos_transactions_invoice_link
            CHECK (invoice_id IS NULL OR invoice_state = 'CREATED');
    END IF;
END $$;
