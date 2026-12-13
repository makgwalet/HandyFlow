-- Own machines charged to a project: an internal cost per day on the machine (not the hire-out rate),
-- and where a deployment says its cost goes. The cost is posted once, when the deployment ends.
ALTER TABLE earthmoving_assets ADD COLUMN IF NOT EXISTS cost_rate_day NUMERIC(12,2);
ALTER TABLE earthmoving_deployments ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
ALTER TABLE earthmoving_deployments ADD COLUMN IF NOT EXISTS project_cost_days INT;
ALTER TABLE earthmoving_deployments ADD COLUMN IF NOT EXISTS project_cost_amount NUMERIC(14,2);
