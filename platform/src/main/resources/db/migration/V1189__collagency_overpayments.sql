-- Collections Agency: remember money paid above the balance owed, instead of letting the balance clamp at zero and losing it.
-- Existing rows start at zero: earlier overpayments were never recorded and cannot be reconstructed here.
ALTER TABLE collagency_debtor_accounts ADD COLUMN IF NOT EXISTS overpaid_amount NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE collagency_trust_transactions ADD COLUMN IF NOT EXISTS overpaid_amount NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE collagency_debtor_accounts DROP CONSTRAINT IF EXISTS chk_collagency_debtor_overpaid;
ALTER TABLE collagency_debtor_accounts ADD CONSTRAINT chk_collagency_debtor_overpaid CHECK (overpaid_amount >= 0);
ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_overpaid;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_overpaid CHECK (overpaid_amount >= 0);
CREATE INDEX IF NOT EXISTS idx_collagency_debtors_overpaid ON collagency_debtor_accounts (tenant_id) WHERE overpaid_amount > 0 AND deleted_at IS NULL;
