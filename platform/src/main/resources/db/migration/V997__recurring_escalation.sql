-- Yearly price increase on a recurring schedule: a percentage, applied to every line's price on the first run on or after the date,
-- then moved on a year. Every increase is recorded so a person can see what changed and when.
ALTER TABLE recurring_schedules ADD COLUMN IF NOT EXISTS escalation_percent NUMERIC(5,2);
ALTER TABLE recurring_schedules ADD COLUMN IF NOT EXISTS next_escalation_on DATE;

CREATE TABLE IF NOT EXISTS inv_recurring_escalations (
    id           UUID           NOT NULL PRIMARY KEY,
    tenant_id    UUID           NOT NULL,
    schedule_id  UUID           NOT NULL,
    applied_on   DATE           NOT NULL,
    percent      NUMERIC(5,2)   NOT NULL,
    total_before NUMERIC(15,2)  NOT NULL,
    total_after  NUMERIC(15,2)  NOT NULL,
    created_at   TIMESTAMP      NOT NULL DEFAULT NOW(),
    -- a schedule is raised once for a given date, even if two nodes run it
    CONSTRAINT uq_inv_recurring_escalation UNIQUE (schedule_id, applied_on)
);
CREATE INDEX IF NOT EXISTS idx_inv_recurring_escalations_schedule ON inv_recurring_escalations (tenant_id, schedule_id, applied_on DESC);
