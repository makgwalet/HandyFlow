-- Which invoice lines, and how much of each, a credit note covers, so a line cannot be credited twice.
-- Credit notes made before this have no rows here; only credits raised by line from now on are tracked.
CREATE TABLE IF NOT EXISTS inv_credit_note_lines (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL,
    credit_note_id UUID NOT NULL,
    invoice_id     UUID NOT NULL,
    line_item_id   UUID NOT NULL,
    quantity       NUMERIC(15,4) NOT NULL CHECK (quantity > 0),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (credit_note_id, line_item_id)
);
CREATE INDEX IF NOT EXISTS idx_inv_cn_lines_invoice ON inv_credit_note_lines (tenant_id, invoice_id);
