-- Recruitment Agency Phase 7b: invoices for approved temp hours. A temp invoice is not tied to a placement, so placement_id may be empty
-- (the unique constraint still allows only one invoice per placement, because empty values are not compared).
ALTER TABLE reca_invoices ALTER COLUMN placement_id DROP NOT NULL;
ALTER TABLE reca_invoices ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'PLACEMENT';
ALTER TABLE reca_invoices ADD CONSTRAINT chk_reca_invoices_kind CHECK (kind IN ('PLACEMENT','TEMP'));
ALTER TABLE reca_invoices ADD CONSTRAINT chk_reca_invoices_placement CHECK (kind = 'TEMP' OR placement_id IS NOT NULL);

-- The invoice that billed a timesheet week; empty until invoiced.
ALTER TABLE reca_timesheets ADD COLUMN invoice_id UUID REFERENCES reca_invoices(id);
CREATE INDEX idx_reca_timesheets_invoice ON reca_timesheets (invoice_id);
