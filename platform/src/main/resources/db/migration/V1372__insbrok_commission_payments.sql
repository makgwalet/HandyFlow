-- Insurance Brokerage: one row per payment recorded on a commission invoice (audit BRK-03).
-- Existing invoices keep their running total; only payments recorded from now on appear here.
CREATE TABLE IF NOT EXISTS insbrok_commission_payments (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    invoice_id  UUID NOT NULL REFERENCES insbrok_commission_invoices (id),
    amount      NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    recorded_by UUID,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_commission_payments_invoice ON insbrok_commission_payments (tenant_id, invoice_id);
