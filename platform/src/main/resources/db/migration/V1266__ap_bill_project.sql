-- V1266: a supplier bill can be charged to a project and one of its budget lines (audit P0-3, job costing).
-- Both or neither. The cost reaches the project when the bill is approved and comes off again if the bill is cancelled.
ALTER TABLE ap_bills ADD COLUMN IF NOT EXISTS project_id             UUID;
ALTER TABLE ap_bills ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
CREATE INDEX IF NOT EXISTS idx_ap_bills_project ON ap_bills (tenant_id, project_id) WHERE project_id IS NOT NULL;
