-- Desk: problem, change and major-incident records. One table for the three kinds (they share a number, an owner, a status
-- flow and a timeline); the columns that belong to one kind are empty for the others. Desk owns these records; tickets are
-- linked to them, never copied into them.
CREATE TABLE desk_records (
    id                  UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    kind                VARCHAR(20)  NOT NULL CHECK (kind IN ('PROBLEM', 'CHANGE', 'MAJOR_INCIDENT')),
    number              VARCHAR(30)  NOT NULL,
    title               VARCHAR(200) NOT NULL,
    description         TEXT,
    status              VARCHAR(20)  NOT NULL,
    priority            VARCHAR(10)  NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    owner_id            UUID,
    created_by          UUID,
    -- problem
    root_cause          TEXT,
    workaround          TEXT,
    -- problem and major incident
    resolution          TEXT,
    -- major incident
    severity            VARCHAR(5)   CHECK (severity IN ('SEV1', 'SEV2', 'SEV3')),
    review              TEXT,
    declared_at         TIMESTAMP,
    -- change
    change_type         VARCHAR(10)  CHECK (change_type IN ('STANDARD', 'NORMAL', 'EMERGENCY')),
    risk                VARCHAR(10)  CHECK (risk IN ('LOW', 'MEDIUM', 'HIGH')),
    planned_start       TIMESTAMP,
    planned_end         TIMESTAMP,
    implementation_plan TEXT,
    backout_plan        TEXT,
    test_plan           TEXT,
    approver_id         UUID,
    approval_status     VARCHAR(15)  NOT NULL DEFAULT 'NOT_REQUIRED' CHECK (approval_status IN ('NOT_REQUIRED', 'PENDING', 'APPROVED', 'REJECTED')),
    approval_comment    VARCHAR(500),
    approved_at         TIMESTAMP,
    outcome_note        VARCHAR(2000),
    resolved_at         TIMESTAMP,
    closed_at           TIMESTAMP,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_desk_record_number UNIQUE (tenant_id, number)
);
CREATE INDEX idx_desk_records_list     ON desk_records (tenant_id, kind, status, created_at DESC);
CREATE INDEX idx_desk_records_approver ON desk_records (tenant_id, approver_id) WHERE approval_status = 'PENDING';
CREATE INDEX idx_desk_records_window   ON desk_records (tenant_id, planned_start, planned_end) WHERE kind = 'CHANGE';

-- Numbers: PRB-2026-000001, CHG-2026-000001, MI-2026-000001. One counter per company, kind and year, taken atomically.
CREATE TABLE desk_record_counters (
    tenant_id  UUID        NOT NULL,
    kind       VARCHAR(20) NOT NULL,
    year       INTEGER     NOT NULL,
    last_value BIGINT      NOT NULL,
    PRIMARY KEY (tenant_id, kind, year)
);

-- Which tickets a record is about (many tickets can point at one problem or major incident).
CREATE TABLE desk_record_tickets (
    record_id UUID      NOT NULL REFERENCES desk_records(id) ON DELETE CASCADE,
    ticket_id UUID      NOT NULL REFERENCES desk_tickets(id) ON DELETE CASCADE,
    tenant_id UUID      NOT NULL,
    linked_by UUID,
    linked_at TIMESTAMP NOT NULL DEFAULT NOW(),
    PRIMARY KEY (record_id, ticket_id)
);
CREATE INDEX idx_desk_record_tickets_ticket ON desk_record_tickets (ticket_id);

-- Notes and status changes, oldest first. For a major incident this is the running timeline.
CREATE TABLE desk_record_updates (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    record_id   UUID         NOT NULL REFERENCES desk_records(id) ON DELETE CASCADE,
    tenant_id   UUID         NOT NULL,
    author_id   UUID,
    author_name VARCHAR(255) NOT NULL,
    kind        VARCHAR(10)  NOT NULL CHECK (kind IN ('NOTE', 'STATUS', 'SYSTEM')),
    body        TEXT         NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_desk_record_updates_record ON desk_record_updates (record_id, created_at);
