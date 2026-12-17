-- A3: raise a draft invoice for a sale on account. Re-runnable. Off by default.
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS invoice_claimed_at TIMESTAMPTZ;
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS invoice_error      VARCHAR(500);
-- An invoice id goes with CREATED, or with NOT_LINKED (an invoice was made but could not be tied back; the id is kept so nobody makes it again).
ALTER TABLE pos_transactions DROP CONSTRAINT IF EXISTS ck_pos_transactions_invoice_link;
ALTER TABLE pos_transactions ADD CONSTRAINT ck_pos_transactions_invoice_link
    CHECK (invoice_id IS NULL OR invoice_state IN ('CREATED', 'NOT_LINKED'));
CREATE INDEX IF NOT EXISTS ix_pos_transactions_account_uninvoiced
    ON pos_transactions (tenant_id, created_at)
    WHERE payment_method = 'ACCOUNT' AND (invoice_state IS NULL OR invoice_state <> 'CREATED');
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS invoice_account_sales BOOLEAN NOT NULL DEFAULT FALSE;
