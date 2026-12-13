-- V1276: health and safety register, pack 1: incidents (with corrective actions) and toolbox talks, per project.
CREATE TABLE IF NOT EXISTS project_safety_incidents (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    project_id       UUID NOT NULL,
    incident_number  INTEGER NOT NULL,
    incident_type    VARCHAR(20) NOT NULL CHECK (incident_type IN ('NEAR_MISS','FIRST_AID','MEDICAL','LOST_TIME','DAMAGE','ENVIRONMENTAL','FATALITY')),
    occurred_on      DATE NOT NULL,
    occurred_time    TIME,
    location         VARCHAR(200),
    description      TEXT NOT NULL,
    injured_name     VARCHAR(200),
    injured_company  VARCHAR(200),
    immediate_action TEXT,
    days_lost        INTEGER NOT NULL DEFAULT 0 CHECK (days_lost >= 0),
    reportable       BOOLEAN NOT NULL DEFAULT FALSE,
    reported_on      DATE,
    report_reference VARCHAR(100),
    root_cause       TEXT,
    status           VARCHAR(14) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','INVESTIGATING','CLOSED')),
    closed_at        TIMESTAMPTZ,
    closed_by_name   VARCHAR(200),
    version          BIGINT NOT NULL DEFAULT 0,
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_safety_incident_number UNIQUE (project_id, incident_number)
);
CREATE INDEX IF NOT EXISTS idx_safety_incidents_project ON project_safety_incidents (tenant_id, project_id, occurred_on DESC);

CREATE TABLE IF NOT EXISTS project_safety_actions (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    incident_id      UUID NOT NULL REFERENCES project_safety_incidents(id) ON DELETE CASCADE,
    description      VARCHAR(500) NOT NULL,
    assigned_to_name VARCHAR(200),
    due_date         DATE,
    done_on          DATE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_safety_actions_incident ON project_safety_actions (incident_id);

CREATE TABLE IF NOT EXISTS project_toolbox_talks (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    project_id      UUID NOT NULL,
    talk_date       DATE NOT NULL,
    topic           VARCHAR(300) NOT NULL,
    presenter       VARCHAR(200),
    attendees       TEXT,
    attendee_count  INTEGER NOT NULL DEFAULT 0 CHECK (attendee_count >= 0),
    notes           TEXT,
    created_by_name VARCHAR(200),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_toolbox_talks_project ON project_toolbox_talks (tenant_id, project_id, talk_date DESC);
