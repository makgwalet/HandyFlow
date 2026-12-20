-- INS-12: a premium can be sent to Accounts Payable as a bill instead of being posted straight to the bank.
ALTER TABLE ins_premium_instalments ADD COLUMN IF NOT EXISTS ap_bill_id UUID;
ALTER TABLE ins_premium_instalments ADD COLUMN IF NOT EXISTS ap_bill_number VARCHAR(80);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ins_instalment_ap_bill ON ins_premium_instalments (ap_bill_id) WHERE ap_bill_id IS NOT NULL;
