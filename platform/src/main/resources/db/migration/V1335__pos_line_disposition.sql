-- POS phase 2D. Re-runnable. What happened to a returned item: back on the shelf (RESELLABLE) or written off (DAMAGED).
-- Only refund lines carry it; empty everywhere else and on refunds made before this (they all went back on the shelf).
ALTER TABLE pos_transaction_items ADD COLUMN IF NOT EXISTS disposition VARCHAR(12);
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_items_disposition') THEN
        ALTER TABLE pos_transaction_items ADD CONSTRAINT ck_pos_items_disposition
            CHECK (disposition IS NULL OR disposition IN ('RESELLABLE', 'DAMAGED'));
    END IF;
END $$;
