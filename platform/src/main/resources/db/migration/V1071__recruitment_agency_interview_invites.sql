-- Recruitment Agency Phase 6h: interview invites and reminders emailed to the candidate.
ALTER TABLE reca_interviews
    ADD COLUMN invite_sent_at    TIMESTAMPTZ,
    ADD COLUMN reminder_sent_at  TIMESTAMPTZ,
    ADD COLUMN invite_sequence   INT NOT NULL DEFAULT 0;

-- What the hourly reminder sweep looks for.
CREATE INDEX idx_reca_interviews_reminder ON reca_interviews (scheduled_at)
    WHERE status = 'SCHEDULED' AND invite_sent_at IS NOT NULL AND reminder_sent_at IS NULL;
