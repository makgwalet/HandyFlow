-- O7: an offline sale saved while stock was short keeps a note for the person who controls stock, until they have dealt with it.
-- Re-runnable. Empty for every existing row.
ALTER TABLE pos_offline_log ADD COLUMN IF NOT EXISTS stock_note VARCHAR(300);
CREATE INDEX IF NOT EXISTS ix_pos_offline_log_stock_open ON pos_offline_log (tenant_id)
    WHERE stock_note IS NOT NULL AND decision IS NULL;
