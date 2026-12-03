-- V1081: Accountant workpaper review controls.
-- Each audit row can now say what happened: the status change (for example "REVIEWED -> SIGNED_OFF"), the reason given
-- for sending a file back, and whether a person reviewed or signed off their own work because nobody else could.
-- Additive and nullable, so old rows and the previous version of the application keep working.
ALTER TABLE acc_workpaper_audit ADD COLUMN IF NOT EXISTS note VARCHAR(500);
