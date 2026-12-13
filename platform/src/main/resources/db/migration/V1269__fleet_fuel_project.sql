-- V1269: a fleet fuel fill-up can be charged to a project and one of its budget lines (audit P0-3, job costing).
-- Both or neither. The cost reaches the project when the fill-up is logged. Fill-ups cannot be edited or deleted, so nothing comes off.
ALTER TABLE fleet_fuel_fillups ADD COLUMN IF NOT EXISTS project_id             UUID;
ALTER TABLE fleet_fuel_fillups ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
CREATE INDEX IF NOT EXISTS idx_fleet_fuel_fillups_project ON fleet_fuel_fillups (tenant_id, project_id) WHERE project_id IS NOT NULL;
