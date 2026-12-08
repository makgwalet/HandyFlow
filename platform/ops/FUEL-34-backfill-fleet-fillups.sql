-- FUEL-34: one-off clean-up of Fleet fill-ups that came from Fuel dispatches.
-- Run with psql against the company database. Nothing changes until you run PART 2.
-- Scope: all companies in the database. To limit it, add  AND f.tenant_id = '<tenant uuid>'  to each query.

-- ============ PART 1: PREVIEW (read only) ============

-- A. Fill-ups with no cost that can be costed from the dispatch (tank average cost at the time).
SELECT count(*) AS to_cost, COALESCE(sum(round(d.litres_dispensed * d.cost_per_litre_at_sale, 2)), 0) AS value_added
FROM fleet_fuel_fillups f
JOIN fuel_dispatches d ON d.id = f.source_fuel_dispatch_id
WHERE f.total_cost IS NULL
  AND d.reversed_at IS NULL AND d.deleted_at IS NULL
  AND d.cost_per_litre_at_sale IS NOT NULL AND d.cost_per_litre_at_sale > 0;

-- B. Fill-ups whose dispatch was reversed or deleted: they should not be in cost per km.
SELECT count(*) AS to_delete, COALESCE(sum(f.total_cost), 0) AS cost_removed
FROM fleet_fuel_fillups f
JOIN fuel_dispatches d ON d.id = f.source_fuel_dispatch_id
WHERE d.reversed_at IS NOT NULL OR d.deleted_at IS NOT NULL;

-- C. Left alone: no cost on the dispatch either, so there is nothing to fill in.
SELECT count(*) AS left_uncosted
FROM fleet_fuel_fillups f
JOIN fuel_dispatches d ON d.id = f.source_fuel_dispatch_id
WHERE f.total_cost IS NULL AND d.reversed_at IS NULL AND d.deleted_at IS NULL
  AND (d.cost_per_litre_at_sale IS NULL OR d.cost_per_litre_at_sale <= 0);

-- ============ PART 2: APPLY (one transaction; check the counts, then COMMIT) ============
-- Delete the line "ROLLBACK;" and keep "COMMIT;" only when the counts match PART 1.

BEGIN;

UPDATE fleet_fuel_fillups f
SET price_per_litre = round(d.cost_per_litre_at_sale, 3),
    total_cost      = round(d.litres_dispensed * d.cost_per_litre_at_sale, 2)
FROM fuel_dispatches d
WHERE d.id = f.source_fuel_dispatch_id
  AND f.total_cost IS NULL
  AND d.reversed_at IS NULL AND d.deleted_at IS NULL
  AND d.cost_per_litre_at_sale IS NOT NULL AND d.cost_per_litre_at_sale > 0;

DELETE FROM fleet_fuel_fillups f
USING fuel_dispatches d
WHERE d.id = f.source_fuel_dispatch_id
  AND (d.reversed_at IS NOT NULL OR d.deleted_at IS NOT NULL);

ROLLBACK;  -- change to COMMIT; once you are happy
