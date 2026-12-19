-- Insurance Brokerage: expiry reminders go out at 30, 14 and 7 days before a policy ends, not every day (audit BRK-10).
-- expiry_reminder_stage remembers the tightest reminder already sent (30, 14 or 7).
-- Policies that were already reminded under the old daily rule are marked with the stage they are in now, so the first sweep after this
-- patch does not send them a second round. Policies never reminded stay empty and get their reminder at the next sweep.
ALTER TABLE insbrok_policies ADD COLUMN IF NOT EXISTS expiry_reminder_stage INTEGER;
UPDATE insbrok_policies
SET expiry_reminder_stage = CASE WHEN expiry_date - CURRENT_DATE <= 7 THEN 7 WHEN expiry_date - CURRENT_DATE <= 14 THEN 14 ELSE 30 END
WHERE expiry_reminder_sent_at IS NOT NULL AND expiry_reminder_stage IS NULL AND status IN ('ACTIVE', 'LAPSED') AND expiry_date IS NOT NULL;
