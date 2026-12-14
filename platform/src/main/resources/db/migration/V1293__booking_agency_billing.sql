-- Booking agency billing: void invoices, the bank account a payment went into, and the details a tax invoice needs.

ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS void_reason VARCHAR(300);
ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS voided_at TIMESTAMPTZ;

ALTER TABLE booka_payments ADD COLUMN IF NOT EXISTS bank_account_id UUID;

ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS vat_number          VARCHAR(20);
ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS bank_name           VARCHAR(100);
ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS bank_account_holder VARCHAR(150);
ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS bank_account_number VARCHAR(40);
ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS bank_branch_code    VARCHAR(20);
ALTER TABLE booka_agency_profiles ADD COLUMN IF NOT EXISTS invoice_terms       TEXT;

-- Payments: an amount is always positive, and an invoice can never be over-collected.
ALTER TABLE booka_payments DROP CONSTRAINT IF EXISTS ck_booka_payment_amount;
ALTER TABLE booka_payments ADD CONSTRAINT ck_booka_payment_amount CHECK (amount > 0) NOT VALID;
ALTER TABLE booka_invoices DROP CONSTRAINT IF EXISTS ck_booka_invoice_paid;
ALTER TABLE booka_invoices ADD CONSTRAINT ck_booka_invoice_paid CHECK (amount_paid >= 0 AND amount_paid <= total) NOT VALID;

-- The nightly overdue job looks only at invoices that can still become overdue.
CREATE INDEX IF NOT EXISTS idx_booka_invoices_due_open ON booka_invoices (due_date) WHERE status IN ('SENT', 'PARTIAL');
