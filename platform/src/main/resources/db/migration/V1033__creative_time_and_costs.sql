-- Time worked on a job, other costs of a job, and the job's default internal hourly rate.
ALTER TABLE cre_jobs ADD COLUMN IF NOT EXISTS default_hourly_rate NUMERIC(10,2);

CREATE TABLE cre_time_entries (
    id          UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id      UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    task_id     UUID          REFERENCES cre_tasks(id) ON DELETE SET NULL,
    user_id     UUID          REFERENCES users(id) ON DELETE SET NULL,
    work_date   DATE          NOT NULL,
    hours       NUMERIC(5,2)  NOT NULL CHECK (hours > 0 AND hours <= 24),
    hourly_rate NUMERIC(10,2) CHECK (hourly_rate IS NULL OR hourly_rate >= 0),
    description VARCHAR(500),
    created_by  UUID          REFERENCES users(id),
    created_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    version     BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_time_entries PRIMARY KEY (id)
);
CREATE INDEX idx_cre_time_job ON cre_time_entries(job_id, work_date DESC);
CREATE INDEX idx_cre_time_user ON cre_time_entries(tenant_id, user_id, work_date);

CREATE TABLE cre_job_costs (
    id          UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id      UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    description VARCHAR(255)  NOT NULL,
    supplier    VARCHAR(255),
    amount      NUMERIC(12,2) NOT NULL CHECK (amount >= 0),
    cost_date   DATE          NOT NULL,
    created_by  UUID          REFERENCES users(id),
    created_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP     NOT NULL DEFAULT NOW(),
    version     BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_job_costs PRIMARY KEY (id)
);
CREATE INDEX idx_cre_costs_job ON cre_job_costs(job_id, cost_date DESC);
