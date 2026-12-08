-- V1139: capacity and resource planning (gap G12).
-- audit_auditor_capacity: how many days an auditor can give to audit work in a plan year.
-- audit_plan_entry_effort: days budgeted for a plan entry (kept apart from audit_plan_entries so approved plans are not edited).
-- audit_plan_allocations: days a named auditor is planned to spend on a plan entry.
-- Nothing here changes existing rows or behaviour. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_auditor_capacity (
    tenant_id      UUID          NOT NULL,
    user_id        UUID          NOT NULL,
    plan_year      INTEGER       NOT NULL CHECK (plan_year BETWEEN 2000 AND 2200),
    available_days NUMERIC(5, 1) NOT NULL CHECK (available_days >= 0 AND available_days <= 366),
    note           VARCHAR(300),
    updated_by     UUID,
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, user_id, plan_year)
);
CREATE TABLE IF NOT EXISTS audit_plan_entry_effort (
    tenant_id     UUID          NOT NULL,
    plan_entry_id UUID          PRIMARY KEY REFERENCES audit_plan_entries (id),
    budget_days   NUMERIC(5, 1) NOT NULL CHECK (budget_days >= 0 AND budget_days <= 1000),
    updated_by    UUID,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS audit_plan_allocations (
    tenant_id     UUID          NOT NULL,
    plan_entry_id UUID          NOT NULL REFERENCES audit_plan_entries (id),
    user_id       UUID          NOT NULL,
    days          NUMERIC(5, 1) NOT NULL CHECK (days > 0 AND days <= 366),
    updated_by    UUID,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (plan_entry_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_audit_plan_allocations_user ON audit_plan_allocations (tenant_id, user_id);
