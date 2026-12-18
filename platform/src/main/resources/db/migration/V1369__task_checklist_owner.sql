-- V1369: a checklist item can have an owner and a due date, so a task can be broken into small jobs for different people.
-- Both are optional; every existing item keeps no owner and no date. Running the script again changes nothing.
ALTER TABLE task_checklist_items ADD COLUMN IF NOT EXISTS assignee_id UUID;
ALTER TABLE task_checklist_items ADD COLUMN IF NOT EXISTS due_date    DATE;
