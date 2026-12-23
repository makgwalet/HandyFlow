-- Tasks: an optional employee reference on a task, and a per-company plan limit on Tasks users (owner decisions of 23 Dec 2026).
--
-- tasks.employee_id: the employee a task is about or for, next to the user assignee (a user remains the assignee). Checked in the application
-- (same company, employment active); no foreign key so Tasks does not depend on the HR tables. Nothing is changed for existing tasks.
--
-- tasks_plan_limits: one row per company that has a limit. enforcement OFF (default, no row needed), MONITOR (count and show) or ENFORCE
-- (refuse assigning a task to a user who is not already assigned in Tasks once the number is reached). The number comes from the commercial
-- catalogue and is set by a platform administrator; no number is shipped. Safe to run twice.

ALTER TABLE tasks ADD COLUMN IF NOT EXISTS employee_id UUID;
CREATE INDEX IF NOT EXISTS idx_tasks_employee ON tasks (tenant_id, employee_id) WHERE employee_id IS NOT NULL AND deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS tasks_plan_limits (
    tenant_id    UUID         PRIMARY KEY REFERENCES tenants(id),
    enforcement  VARCHAR(10)  NOT NULL DEFAULT 'OFF' CHECK (enforcement IN ('OFF','MONITOR','ENFORCE')),
    user_limit   INT          CHECK (user_limit IS NULL OR user_limit >= 1),
    updated_by   UUID,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
