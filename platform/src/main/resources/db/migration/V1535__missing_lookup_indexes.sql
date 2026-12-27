-- V1535: the four columns of audit finding H15 that were searched without an index. The other five of that list have one already:
-- fuel_deliveries(order_id), role_assignments(role_id), subscriptions(past_due_since), the lines of invoices and quotes, admin_tenant_invoices.
--
-- CONCURRENTLY: people can keep saving while an index builds. It cannot run inside a transaction, so this file has a .conf file beside it.
-- A build that is interrupted leaves an unusable index behind, so each one is dropped first; that makes this file safe to run again.
-- What each one costs and brings, on realistic numbers of rows: docs/platform/INDEXES_V1535_V1536.md
--
-- ROLLBACK:
--   DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_prescriptions_consultation;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_tank;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_site;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_event_guests_tier;
--   DELETE FROM flyway_schema_history WHERE version = '1535';

DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_prescriptions_consultation;
CREATE INDEX CONCURRENTLY idx_clinic_prescriptions_consultation ON clinic_prescriptions (consultation_id);

DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_tank;
CREATE INDEX CONCURRENTLY idx_fuel_deliveries_tank ON fuel_deliveries (tank_id);

DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_site;
CREATE INDEX CONCURRENTLY idx_fuel_deliveries_site ON fuel_deliveries (site_id);

DROP INDEX CONCURRENTLY IF EXISTS idx_event_guests_tier;
CREATE INDEX CONCURRENTLY idx_event_guests_tier ON event_guests (tier_id);
