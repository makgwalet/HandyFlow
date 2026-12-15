-- POS hardening, phase 1A-6 (audit F-07, F-23). Re-runnable. Additive.
-- A refund line now records which sale line it returns. Older refund lines stay null and are matched as before.
ALTER TABLE pos_transaction_items
    ADD COLUMN IF NOT EXISTS original_item_id UUID;
CREATE INDEX IF NOT EXISTS idx_pos_txn_items_original_item
    ON pos_transaction_items (original_item_id) WHERE original_item_id IS NOT NULL;
