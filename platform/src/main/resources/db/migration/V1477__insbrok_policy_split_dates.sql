-- Insurance Brokerage: a policy's adviser split can start on a date. The report and the adviser statement use, for each income line, the split in force
-- on that line's own date, so changing a split from a date no longer restates earlier months.
-- Rows made before this keep applying from the beginning (2000-01-01). A row with no adviser and no percent means "not split from this date" (back to
-- the client's adviser). Holds no names or identity numbers.

ALTER TABLE insbrok_policy_splits ADD COLUMN IF NOT EXISTS effective_from DATE NOT NULL DEFAULT DATE '2000-01-01';
ALTER TABLE insbrok_policy_splits ALTER COLUMN adviser_user_id DROP NOT NULL;
ALTER TABLE insbrok_policy_splits ALTER COLUMN percent DROP NOT NULL;
ALTER TABLE insbrok_policy_splits DROP CONSTRAINT IF EXISTS insbrok_policy_splits_tenant_id_policy_id_adviser_user_id_key;
CREATE UNIQUE INDEX IF NOT EXISTS ux_insbrok_policy_splits_version ON insbrok_policy_splits (tenant_id, policy_id, effective_from, adviser_user_id);
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_insbrok_policy_splits_marker') THEN
        ALTER TABLE insbrok_policy_splits ADD CONSTRAINT chk_insbrok_policy_splits_marker CHECK ((adviser_user_id IS NULL) = (percent IS NULL));
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_insbrok_policy_splits_dates ON insbrok_policy_splits (tenant_id, policy_id, effective_from);
