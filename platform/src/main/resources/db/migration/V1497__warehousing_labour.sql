-- Warehousing: labour time. A worker starts and stops a timer against a task type; one running timer per worker.
-- Closed timers are never edited: a supervisor adds a correction (plus or minus minutes, with a reason). No pay, rates or targets here.
-- New tables only. Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_labour_timers (
    id           UUID PRIMARY KEY,
    tenant_id    UUID         NOT NULL,
    warehouse_id UUID         NOT NULL REFERENCES whse_warehouses (id),
    user_id      UUID         NOT NULL,
    task_type    VARCHAR(20)  NOT NULL,
    started_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ended_at     TIMESTAMPTZ,
    stopped_by   UUID,
    CONSTRAINT chk_whse_labour_task CHECK (task_type IN ('RECEIVE','PUTAWAY','PICK','PACK','COUNT','LOAD','OTHER')),
    CONSTRAINT chk_whse_labour_times CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_whse_labour_one_running ON whse_labour_timers (tenant_id, user_id) WHERE ended_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_whse_labour_timers_range ON whse_labour_timers (tenant_id, started_at);

CREATE TABLE IF NOT EXISTS whse_labour_corrections (
    id           UUID PRIMARY KEY,
    tenant_id    UUID         NOT NULL,
    warehouse_id UUID         NOT NULL REFERENCES whse_warehouses (id),
    user_id      UUID         NOT NULL,
    work_date    DATE         NOT NULL,
    task_type    VARCHAR(20)  NOT NULL,
    minutes      INTEGER      NOT NULL,
    reason       VARCHAR(500) NOT NULL,
    created_by   UUID         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_whse_labour_corr_task CHECK (task_type IN ('RECEIVE','PUTAWAY','PICK','PACK','COUNT','LOAD','OTHER')),
    CONSTRAINT chk_whse_labour_corr_min CHECK (minutes <> 0 AND minutes BETWEEN -1440 AND 1440)
);
CREATE INDEX IF NOT EXISTS idx_whse_labour_corr_range ON whse_labour_corrections (tenant_id, work_date);
