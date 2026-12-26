-- V1516: Agriculture livestock budgets for a date range (a financial year, say), beside the season budgets of V1515.
-- Design: docs/agriculture/AGRICULTURE-BUDGETS-2026-12-26.md (section "Period budgets").
--
-- Nothing changes for anyone on the day this runs: no permission is added (AGRICULTURE_BUDGET_MANAGE from V1515 covers both kinds),
-- every existing budget stays a SEASON budget, and nothing is granted.
-- A PERIOD budget has a start and end date instead of a season. Its actuals count the farm's livestock (animals, groups and costs or
-- sales aimed at an enterprise) dated inside the range. Crop cycles stay in season budgets, so nothing is counted twice.

ALTER TABLE ag_budgets ADD COLUMN IF NOT EXISTS kind         VARCHAR(10) NOT NULL DEFAULT 'SEASON';
ALTER TABLE ag_budgets ADD COLUMN IF NOT EXISTS period_start DATE;
ALTER TABLE ag_budgets ADD COLUMN IF NOT EXISTS period_end   DATE;
ALTER TABLE ag_budgets ALTER COLUMN season_id DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ag_budgets_kind') THEN
        ALTER TABLE ag_budgets ADD CONSTRAINT ck_ag_budgets_kind CHECK (
            (kind = 'SEASON' AND season_id IS NOT NULL AND period_start IS NULL AND period_end IS NULL)
         OR (kind = 'PERIOD' AND season_id IS NULL AND period_start IS NOT NULL AND period_end IS NOT NULL AND period_end >= period_start));
    END IF;
END $$;

-- one draft and one approved budget per farm and date range at a time (older ones are SUPERSEDED)
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_period_draft
    ON ag_budgets (tenant_id, farm_id, period_start, period_end) WHERE kind = 'PERIOD' AND status = 'DRAFT';
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_period_approved
    ON ag_budgets (tenant_id, farm_id, period_start, period_end) WHERE kind = 'PERIOD' AND status = 'APPROVED';
