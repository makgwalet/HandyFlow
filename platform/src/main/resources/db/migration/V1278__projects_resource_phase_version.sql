-- PRJ-48: optimistic locking on resources and phases (audit P1-8, the part PRJ-08 left). Two people editing the same resource or phase
-- no longer overwrite each other silently; the second save is told it was changed by someone else. Existing rows start at version 0.
-- Tasks are still left out on purpose: the schedule engine rewrites many tasks at once.
ALTER TABLE project_resources ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE project_phases    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
