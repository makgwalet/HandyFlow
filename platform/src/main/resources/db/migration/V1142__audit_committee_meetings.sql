-- V1142: audit committee meetings, their pack of issued reports and the decisions taken (gap G18).
-- A committee member with AUDIT_COMMITTEE_READ alone can read the meetings, the reports in a pack and the decisions; they need no other audit access.
-- The head of internal audit prepares the meeting and records decisions. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_committee_meetings (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    title        VARCHAR(200) NOT NULL,
    meeting_date DATE         NOT NULL,
    agenda       VARCHAR(2000),
    status       VARCHAR(10)  NOT NULL DEFAULT 'PLANNED' CHECK (status IN ('PLANNED', 'HELD', 'CANCELLED')),
    created_by   UUID,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    closed_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_audit_committee_meetings_tenant ON audit_committee_meetings (tenant_id, meeting_date DESC);

CREATE TABLE IF NOT EXISTS audit_committee_pack_items (
    meeting_id UUID        NOT NULL REFERENCES audit_committee_meetings (id),
    report_id  UUID        NOT NULL REFERENCES audit_reports (id),
    tenant_id  UUID        NOT NULL,
    added_by   UUID,
    added_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (meeting_id, report_id)
);

CREATE TABLE IF NOT EXISTS audit_committee_decisions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL,
    meeting_id  UUID          NOT NULL REFERENCES audit_committee_meetings (id),
    decision    VARCHAR(1000) NOT NULL,
    owner_name  VARCHAR(100),
    due_date    DATE,
    status      VARCHAR(5)    NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DONE')),
    done_note   VARCHAR(500),
    recorded_by UUID,
    recorded_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    done_at     TIMESTAMPTZ,
    CONSTRAINT chk_audit_committee_done CHECK ((status = 'DONE') = (done_note IS NOT NULL AND done_at IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_audit_committee_decisions_meeting ON audit_committee_decisions (meeting_id);
