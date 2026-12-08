-- V1146: a committee meeting is reminded about once, a few days before it (gap G18). Nothing existing is changed. Re-runnable.
ALTER TABLE audit_committee_meetings ADD COLUMN IF NOT EXISTS reminded_at TIMESTAMPTZ;
