-- Insurance Brokerage: a commission payment can name the bank account it was paid into; when it does, it is posted to the ledger once
-- (money in the bank, receivable cleared). Payments recorded before this, or without a bank account, are not posted, as before.
ALTER TABLE insbrok_commission_payments ADD COLUMN IF NOT EXISTS bank_account_id UUID;
CREATE INDEX IF NOT EXISTS idx_insbrok_commission_payments_recent ON insbrok_commission_payments (tenant_id, invoice_id, recorded_at);
