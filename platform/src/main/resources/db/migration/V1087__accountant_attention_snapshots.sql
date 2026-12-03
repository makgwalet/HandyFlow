-- V1087: a daily practice-wide snapshot of the Needs attention counts, so the screen can show trends over time.
-- One row per practice per day. Practice-wide totals (not per client), so only people who see all clients are shown them.
-- Uses ACCOUNTANT_PRACTICE_READ. Re-runnable.

CREATE TABLE IF NOT EXISTS acc_attention_snapshots (
    tenant_id              UUID NOT NULL,
    snapshot_date          DATE NOT NULL,
    overdue_deadlines      INTEGER NOT NULL DEFAULT 0,
    deadlines_next_14      INTEGER NOT NULL DEFAULT 0,
    clients_late_documents INTEGER NOT NULL DEFAULT 0,
    clients_fica_gap       INTEGER NOT NULL DEFAULT 0,
    unbilled_wip           NUMERIC(15, 2) NOT NULL DEFAULT 0,
    wip_over_60            NUMERIC(15, 2) NOT NULL DEFAULT 0,
    overdue_debtors        NUMERIC(15, 2) NOT NULL DEFAULT 0,
    service_runs_due       INTEGER NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, snapshot_date)
);
