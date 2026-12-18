-- V1368: one row of Tasks settings per company. daily_digest is OFF until an administrator turns it on.
-- With it on, each person gets one morning message listing their overdue and soon-due tasks, in place of one message per task.
-- Running the script again changes nothing.
CREATE TABLE IF NOT EXISTS task_settings (
    tenant_id    UUID        NOT NULL,
    daily_digest BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_at   TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_by   UUID,
    CONSTRAINT pk_task_settings PRIMARY KEY (tenant_id)
);
