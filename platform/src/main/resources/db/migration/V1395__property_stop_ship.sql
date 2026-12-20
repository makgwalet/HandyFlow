-- Property PR-1 (stop-ship fixes). Safe to run twice.

-- 1. Two people recording a payment at once: the second now gets a clear conflict instead of silently overwriting the first.
ALTER TABLE lease_payments ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- 2. When a fixed-term lease passes its end date it carries on month to month (CPA s14); the date it did so is kept.
ALTER TABLE leases ADD COLUMN IF NOT EXISTS month_to_month_since DATE;

-- 3. Units of a property that was deleted earlier stay out of every list from now on.
UPDATE property_units u
   SET deleted_at = p.deleted_at
  FROM properties p
 WHERE u.property_id = p.id AND p.deleted_at IS NOT NULL AND u.deleted_at IS NULL;

-- 4. One active lease per unit. Only created when the data already obeys the rule, so this can never stop the app starting;
--    if it does not, the notice below says which units to fix and the next migration can add the index.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM leases WHERE status = 'ACTIVE' AND deleted_at IS NULL GROUP BY unit_id HAVING COUNT(*) > 1) THEN
        RAISE NOTICE 'uq_leases_one_active_per_unit NOT created: some units already have more than one ACTIVE lease. Terminate the extra leases, then create the index by hand.';
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_leases_one_active_per_unit
            ON leases (unit_id) WHERE status = 'ACTIVE' AND deleted_at IS NULL;
    END IF;
END $$;
