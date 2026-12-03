-- V1102: V1095 created audit_workpaper_files.content_sha256 as CHAR(64), but the entity maps it as a string (VARCHAR) and schema validation at
-- start-up refused the mismatch. Change the column to VARCHAR(64). Every value is exactly 64 hex characters, so nothing changes in the data.
-- audit_workpaper_access_log.sha256_seen stays CHAR(64): it is read through JDBC, not mapped by Hibernate. Re-runnable.

ALTER TABLE audit_workpaper_files ALTER COLUMN content_sha256 TYPE VARCHAR(64);
