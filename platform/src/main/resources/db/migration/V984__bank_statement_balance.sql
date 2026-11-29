-- The bank's own balance after a statement line, as given in the imported file. balance_after stays the books' running
-- balance (it is restated in date order whenever lines change); this is what the statement itself said.
ALTER TABLE acc_bank_transactions ADD COLUMN IF NOT EXISTS bank_balance NUMERIC(15,2);
