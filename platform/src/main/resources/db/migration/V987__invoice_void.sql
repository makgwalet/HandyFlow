-- Voiding an unpaid, uncredited invoice: who, when and why. The invoice keeps its number and becomes CANCELLED.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS voided_at TIMESTAMPTZ;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS voided_by UUID;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS void_reason VARCHAR(500);
