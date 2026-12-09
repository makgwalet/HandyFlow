-- Audit Practice: random and systematic selection. The method, the seed and a fingerprint of the population are kept so the selection can be repeated and checked.
-- Existing samples stay judgmental. Re-runnable.
ALTER TABLE ap_samples ADD COLUMN IF NOT EXISTS selection_method VARCHAR(12) NOT NULL DEFAULT 'JUDGMENTAL' CHECK (selection_method IN ('JUDGMENTAL', 'RANDOM', 'SYSTEMATIC'));
ALTER TABLE ap_samples ADD COLUMN IF NOT EXISTS seed BIGINT;
ALTER TABLE ap_samples ADD COLUMN IF NOT EXISTS population_hash VARCHAR(64);
