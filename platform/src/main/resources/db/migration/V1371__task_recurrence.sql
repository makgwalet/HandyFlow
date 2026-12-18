-- V1371: a task can repeat. When it is completed, the next copy is created with the next due date (see TasksRecurrenceRules).
-- recurrence_unit is DAY, WEEK or MONTH and recurrence_every is how many of them between copies; both are empty for a task that does not repeat,
-- which is every existing task. recurrence_spawned_at is set when the next copy has been made, so finishing, re-opening and finishing a task
-- again never makes a second copy. Running the script again changes nothing.
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS recurrence_unit       VARCHAR(10);
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS recurrence_every      INTEGER;
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS recurrence_spawned_at TIMESTAMP;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_tasks_recurrence') THEN
        ALTER TABLE tasks ADD CONSTRAINT ck_tasks_recurrence CHECK (
            (recurrence_unit IS NULL AND recurrence_every IS NULL)
            OR (recurrence_unit IN ('DAY', 'WEEK', 'MONTH') AND recurrence_every BETWEEN 1 AND 99)) NOT VALID;
    END IF;
END $$;
