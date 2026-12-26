-- V1522: find the lines of one quote without reading the whole table (audit finding H15).
--
-- CONCURRENTLY: people can keep saving quotes while it builds. It cannot run inside a transaction, so this file holds nothing else and has a
-- .conf file beside it, and Flyway must hold its lock for the session (spring.flyway.postgresql.transactional-lock: false) or it waits for ever.
-- If a build is interrupted it leaves an unusable index behind, so any leftover is dropped first; that makes this safe to run again.
--
-- ROLLBACK:
--   DROP INDEX CONCURRENTLY IF EXISTS idx_quote_line_items_quote_sort;
--   DELETE FROM flyway_schema_history WHERE version = '1522';

DROP INDEX CONCURRENTLY IF EXISTS idx_quote_line_items_quote_sort;
CREATE INDEX CONCURRENTLY idx_quote_line_items_quote_sort ON quote_line_items (quote_id, sort_order);
