-- A recurring schedule can leave each invoice it makes as a DRAFT for a person to check and issue, instead of issuing and emailing it.
ALTER TABLE recurring_schedules ADD COLUMN IF NOT EXISTS review_before_issue BOOLEAN NOT NULL DEFAULT FALSE;
