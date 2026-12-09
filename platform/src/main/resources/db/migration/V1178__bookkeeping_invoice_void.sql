-- Voiding an invoice raised by mistake: who, when and why. The invoice row stays, with status VOID.
ALTER TABLE bk_invoices ADD COLUMN IF NOT EXISTS voided_at   TIMESTAMPTZ;
ALTER TABLE bk_invoices ADD COLUMN IF NOT EXISTS void_reason TEXT;
ALTER TABLE bk_invoices ADD COLUMN IF NOT EXISTS voided_by   UUID;
