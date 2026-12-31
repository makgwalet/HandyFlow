-- Two people who approved at the same moment could leave a request open for ever, or finish it twice. The code now locks the request first; the version is a second guard: a change that was
-- made on old data is refused. Requests that are already stuck are not touched here: docs/platform/APPROVALS_STUCK.sql lists them.
--
-- Way back (the code before this version works with these columns too, so they may stay):
--   ALTER TABLE approval_requests DROP COLUMN version; ALTER TABLE approval_steps DROP COLUMN version;
--   DELETE FROM flyway_schema_history WHERE version = '1556';
ALTER TABLE approval_requests ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE approval_steps ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
