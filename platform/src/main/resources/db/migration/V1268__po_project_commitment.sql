-- V1268: a purchase order can be charged to a project and one of its budget lines (audit P0-3, job costing).
-- project_committed is what the PO has put on the project as a commitment (base currency, ex VAT); project_commit_seq numbers the
-- adjustments so each posting to the project has its own key.
ALTER TABLE sc_purchase_orders ADD COLUMN IF NOT EXISTS project_id             UUID;
ALTER TABLE sc_purchase_orders ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
ALTER TABLE sc_purchase_orders ADD COLUMN IF NOT EXISTS project_committed      NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE sc_purchase_orders ADD COLUMN IF NOT EXISTS project_commit_seq     INTEGER       NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS idx_sc_po_project ON sc_purchase_orders (tenant_id, project_id) WHERE project_id IS NOT NULL;
