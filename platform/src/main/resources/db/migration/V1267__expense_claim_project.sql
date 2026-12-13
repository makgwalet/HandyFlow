-- V1267: an expense claim can be charged to a project and one of its budget lines (audit P0-3, job costing).
-- Both or neither. The cost reaches the project when the claim is approved. An approved claim cannot be withdrawn, so nothing comes off.
ALTER TABLE expense_claims ADD COLUMN IF NOT EXISTS project_id             UUID;
ALTER TABLE expense_claims ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
CREATE INDEX IF NOT EXISTS idx_expense_claims_project ON expense_claims (tenant_id, project_id) WHERE project_id IS NOT NULL;
