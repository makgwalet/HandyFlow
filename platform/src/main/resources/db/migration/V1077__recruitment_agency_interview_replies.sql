-- Recruitment Agency Phase 6k: the candidate confirms or declines an interview from the link in the email or SMS.
ALTER TABLE reca_interviews
    ADD COLUMN response_token          VARCHAR(64),
    ADD COLUMN candidate_response      VARCHAR(10),
    ADD COLUMN candidate_response_at   TIMESTAMPTZ,
    ADD COLUMN candidate_response_note VARCHAR(300),
    ADD COLUMN sms_sent_at             TIMESTAMPTZ;

CREATE UNIQUE INDEX uq_reca_interviews_response_token ON reca_interviews (response_token) WHERE response_token IS NOT NULL;
ALTER TABLE reca_interviews ADD CONSTRAINT chk_reca_interviews_response CHECK (candidate_response IS NULL OR candidate_response IN ('CONFIRMED','DECLINED'));
