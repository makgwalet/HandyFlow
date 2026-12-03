-- V1100: management responses to audit findings keep their history. Each response records a position (accepted, partly accepted,
-- disagreed), the text, who it is from and who recorded it. Rows can be added but never changed or deleted; the finding's own
-- management_response column keeps showing the latest text, so reports and screens that read it are unchanged.
-- A response already on a finding is copied in as revision 1 with no position (it was recorded before positions existed). Re-runnable.

CREATE TABLE IF NOT EXISTS audit_finding_responses (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    finding_id    UUID         NOT NULL REFERENCES audit_findings (id),
    revision      INTEGER      NOT NULL,
    position      VARCHAR(16),
    response      TEXT         NOT NULL,
    responder_id  UUID,
    recorded_by   UUID,
    recorded_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_audit_finding_response_position CHECK (position IS NULL OR position IN ('ACCEPTED', 'PARTLY_ACCEPTED', 'DISAGREED')),
    CONSTRAINT uq_audit_finding_response_revision UNIQUE (finding_id, revision)
);
CREATE INDEX IF NOT EXISTS idx_audit_finding_responses_finding ON audit_finding_responses (tenant_id, finding_id, revision DESC);

INSERT INTO audit_finding_responses (tenant_id, finding_id, revision, position, response, recorded_at)
SELECT f.tenant_id, f.id, 1, NULL, f.management_response, f.created_at
FROM audit_findings f
WHERE f.management_response IS NOT NULL AND btrim(f.management_response) <> ''
  AND NOT EXISTS (SELECT 1 FROM audit_finding_responses r WHERE r.finding_id = f.id);

CREATE OR REPLACE FUNCTION audit_finding_responses_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_finding_responses is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_finding_responses_immutable ON audit_finding_responses;
CREATE TRIGGER trg_audit_finding_responses_immutable BEFORE UPDATE OR DELETE ON audit_finding_responses
    FOR EACH ROW EXECUTE FUNCTION audit_finding_responses_immutable();
