-- Client portal: one link per job, no login. The 64-character token is the key. A job has at most one working link; making a new one withdraws the old.
CREATE TABLE cre_job_portals (
    id             UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id         UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    token          VARCHAR(64)  NOT NULL,
    expires_at     TIMESTAMP    NOT NULL,
    revoked_at     TIMESTAMP,
    allow_actions  BOOLEAN      NOT NULL DEFAULT FALSE,
    show_comments  BOOLEAN      NOT NULL DEFAULT FALSE,
    view_count     INT          NOT NULL DEFAULT 0,
    last_viewed_at TIMESTAMP,
    created_by     UUID         REFERENCES users(id),
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    version        BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_job_portals PRIMARY KEY (id),
    CONSTRAINT uq_cre_job_portal_token UNIQUE (token)
);
CREATE UNIQUE INDEX uq_cre_job_portal_active ON cre_job_portals(job_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_cre_job_portals_job ON cre_job_portals(job_id, created_at DESC);
