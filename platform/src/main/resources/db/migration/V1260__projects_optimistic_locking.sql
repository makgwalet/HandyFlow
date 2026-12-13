-- V1260: optimistic locking (audit P1-8). Two people editing the same risk, snag or change order no longer overwrite each other silently:
-- the second save is refused with a "changed by someone else" message. Existing rows start at version 0.
-- Tasks are deliberately left out: the schedule engine rewrites many tasks at once and would collide with every edit.
ALTER TABLE project_risks ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE snag_items    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE change_orders ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
