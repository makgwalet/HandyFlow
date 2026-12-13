-- V1275: remember the rating a risk's owner was last told about, so the daily escalation email goes out when a risk gets WORSE, not
-- every time anyone edits an open amber or red risk. Existing risks start as "already told" so nobody gets a flood on deploy.
ALTER TABLE project_risks ADD COLUMN IF NOT EXISTS notified_rating VARCHAR(10);
UPDATE project_risks SET notified_rating = rating WHERE notified_rating IS NULL;
