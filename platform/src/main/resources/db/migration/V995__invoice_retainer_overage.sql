-- Hours over a retainer's commitment that have been put on an invoice, so the same hours are never billed twice.
-- An overage invoice that is cancelled or deleted stops counting (the service joins to the invoice), so its hours can be billed again.
CREATE TABLE IF NOT EXISTS inv_retainer_overage (
    id                  UUID           NOT NULL PRIMARY KEY,
    tenant_id           UUID           NOT NULL,
    retainer_invoice_id UUID           NOT NULL,
    overage_invoice_id  UUID           NOT NULL,
    hours               NUMERIC(10,2)  NOT NULL CHECK (hours > 0),
    rate                NUMERIC(15,2)  NOT NULL,
    created_at          TIMESTAMP      NOT NULL DEFAULT NOW(),
    created_by          UUID
);
CREATE INDEX IF NOT EXISTS idx_inv_retainer_overage_retainer ON inv_retainer_overage (tenant_id, retainer_invoice_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_inv_retainer_overage_invoice ON inv_retainer_overage (overage_invoice_id);
