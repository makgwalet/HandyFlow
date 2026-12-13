-- PRJ-35: permits to work and site inductions (health and safety pack 2). Safe to run twice.
CREATE TABLE IF NOT EXISTS project_work_permits (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    project_id      UUID NOT NULL,
    permit_number   INTEGER NOT NULL,
    permit_type     VARCHAR(20) NOT NULL CHECK (permit_type IN ('HOT_WORK','HEIGHTS','CONFINED_SPACE','EXCAVATION','ELECTRICAL','LIFTING','OTHER')),
    description     VARCHAR(2000) NOT NULL,
    location        VARCHAR(200),
    holder_name     VARCHAR(200) NOT NULL,
    holder_company  VARCHAR(200),
    precautions     TEXT,
    valid_from      DATE NOT NULL,
    valid_until     DATE NOT NULL,
    status          VARCHAR(12) NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('ISSUED','CLOSED','CANCELLED')),
    issued_by_name  VARCHAR(200),
    closed_on       DATE,
    closed_by_name  VARCHAR(200),
    close_note      VARCHAR(1000),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_permit_dates CHECK (valid_until >= valid_from),
    CONSTRAINT uq_permit_number UNIQUE (project_id, permit_number)
);
CREATE INDEX IF NOT EXISTS idx_work_permits_project ON project_work_permits (tenant_id, project_id, status);

CREATE TABLE IF NOT EXISTS project_site_inductions (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    project_id      UUID NOT NULL,
    person_name     VARCHAR(200) NOT NULL,
    company         VARCHAR(200),
    inducted_on     DATE NOT NULL,
    valid_until     DATE,
    topics          VARCHAR(1000),
    inducted_by     VARCHAR(200),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_induction_dates CHECK (valid_until IS NULL OR valid_until >= inducted_on)
);
CREATE INDEX IF NOT EXISTS idx_site_inductions_project ON project_site_inductions (tenant_id, project_id, inducted_on DESC);
