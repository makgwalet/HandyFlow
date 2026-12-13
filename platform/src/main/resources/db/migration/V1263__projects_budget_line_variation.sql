-- V1263: a budget line is a variation because it says so, not because its description starts with "Change Order:" (audit P1-10).
-- Lines made by an approved change order are flagged from now on; lines that already have the prefix are flagged here.
ALTER TABLE project_budget_lines ADD COLUMN IF NOT EXISTS is_variation BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE project_budget_lines SET is_variation = TRUE
 WHERE is_variation = FALSE AND description LIKE 'Change Order:%';
