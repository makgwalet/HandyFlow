-- A job's work plan: milestones (stages of the job) and tasks (the work, optionally under a milestone).
CREATE TABLE cre_milestones (
    id           UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id       UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    title        VARCHAR(255) NOT NULL,
    due_date     DATE,
    status       VARCHAR(10)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','DONE')),
    completed_at TIMESTAMP,
    sort_order   INT          NOT NULL DEFAULT 0,
    created_by   UUID         REFERENCES users(id),
    created_at   TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMP    NOT NULL DEFAULT NOW(),
    version      BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_milestones PRIMARY KEY (id)
);
CREATE INDEX idx_cre_milestones_job ON cre_milestones(job_id, sort_order);

CREATE TABLE cre_tasks (
    id              UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id          UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    milestone_id    UUID         REFERENCES cre_milestones(id) ON DELETE SET NULL,
    title           VARCHAR(255) NOT NULL,
    description     TEXT,
    status          VARCHAR(15)  NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','IN_PROGRESS','DONE')),
    assigned_to     UUID         REFERENCES users(id) ON DELETE SET NULL,
    due_date        DATE,
    estimated_hours NUMERIC(7,2),
    completed_at    TIMESTAMP,
    sort_order      INT          NOT NULL DEFAULT 0,
    created_by      UUID         REFERENCES users(id),
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_tasks PRIMARY KEY (id)
);
CREATE INDEX idx_cre_tasks_job ON cre_tasks(job_id, sort_order);
CREATE INDEX idx_cre_tasks_assignee ON cre_tasks(tenant_id, assigned_to) WHERE status <> 'DONE';
