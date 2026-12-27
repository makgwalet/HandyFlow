-- V1539: the newest days of a heavy measure are read from the records themselves, by day. Without a lock on the tables.
-- A build that is interrupted leaves an unusable index behind, so each one is dropped first; that makes this file safe to run again.
--
-- ROLLBACK:
--   DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_issued;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_credit_notes_issued;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_dispatches_day;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_delivered;
--   DELETE FROM flyway_schema_history WHERE version = '1539';

DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_issued;
CREATE INDEX CONCURRENTLY idx_invoices_issued ON invoices (tenant_id, issued_at) WHERE deleted_at IS NULL;

DROP INDEX CONCURRENTLY IF EXISTS idx_credit_notes_issued;
CREATE INDEX CONCURRENTLY idx_credit_notes_issued ON credit_notes (tenant_id, issued_at) WHERE status = 'ISSUED';

DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_dispatches_day;
CREATE INDEX CONCURRENTLY idx_fuel_dispatches_day ON fuel_dispatches (tenant_id, dispatched_at) WHERE deleted_at IS NULL AND reversed_at IS NULL;

DROP INDEX CONCURRENTLY IF EXISTS idx_fuel_deliveries_delivered;
CREATE INDEX CONCURRENTLY idx_fuel_deliveries_delivered ON fuel_deliveries (tenant_id, delivered_at) WHERE deleted_at IS NULL AND status = 'DELIVERED';
