-- V1145: committee members acknowledge or question a report in a meeting pack (gap G18). Nothing existing is changed. Re-runnable.
-- One acknowledgement per member per report; a question stays on record with the head of audit's answer.
CREATE TABLE IF NOT EXISTS audit_committee_responses (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL,
    meeting_id  UUID          NOT NULL REFERENCES audit_committee_meetings (id),
    report_id   UUID          NOT NULL REFERENCES audit_reports (id),
    user_id     UUID          NOT NULL,
    kind        VARCHAR(12)   NOT NULL CHECK (kind IN ('ACKNOWLEDGED', 'QUESTION')),
    body        VARCHAR(1000),
    answer      VARCHAR(1000),
    answered_by UUID,
    answered_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_audit_committee_question_text CHECK (kind <> 'QUESTION' OR body IS NOT NULL),
    CONSTRAINT chk_audit_committee_answer CHECK (kind = 'QUESTION' OR answer IS NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_committee_ack ON audit_committee_responses (meeting_id, report_id, user_id) WHERE kind = 'ACKNOWLEDGED';
CREATE INDEX IF NOT EXISTS idx_audit_committee_responses_meeting ON audit_committee_responses (tenant_id, meeting_id);
