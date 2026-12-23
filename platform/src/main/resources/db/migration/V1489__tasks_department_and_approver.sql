-- Tasks: an optional department and an optional approver on a task (owner decisions of 23 Dec 2026: employee is not the only kind of assignee;
-- creator, owner, assignee and approver are separate).
--
-- tasks.department: the HR department a task is for (the name as HR holds it). A label for who the task is for; one named person still does the work.
-- tasks.approver_id: a platform user who must sign off. While a task has an approver, only that person (or a Tasks administrator) can move it into a
--   done column or complete it. The approver is never the assignee. No approver = nothing changes (the default for every existing task).
-- tasks.approval_requested_at: when the assignee said it is ready for sign-off.
-- Checked in the application; no foreign keys, so Tasks does not depend on the HR tables. Safe to run twice.

ALTER TABLE tasks ADD COLUMN IF NOT EXISTS department VARCHAR(100);
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS approver_id UUID;
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS approval_requested_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_tasks_department ON tasks (tenant_id, department) WHERE department IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_tasks_approver ON tasks (tenant_id, approver_id) WHERE approver_id IS NOT NULL AND deleted_at IS NULL;
