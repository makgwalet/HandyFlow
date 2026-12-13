-- Own-tank fuel charged to a project: where the dispatch said to charge it (vehicle dispatches only).
ALTER TABLE fuel_dispatches ADD COLUMN IF NOT EXISTS project_id UUID;
ALTER TABLE fuel_dispatches ADD COLUMN IF NOT EXISTS project_budget_line_id UUID;
