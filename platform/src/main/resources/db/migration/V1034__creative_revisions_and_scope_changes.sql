-- Revision rounds taken on a job, and requests to change the agreed scope.
CREATE TABLE cre_revisions (
    id           UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id       UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    round_number INT          NOT NULL CHECK (round_number > 0),
    reason       VARCHAR(1000),
    requested_by UUID         REFERENCES users(id) ON DELETE SET NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_cre_revisions PRIMARY KEY (id),
    CONSTRAINT uq_cre_revision_round UNIQUE (job_id, round_number)
);

CREATE TABLE cre_scope_changes (
    id            UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    title         VARCHAR(255)  NOT NULL,
    description   VARCHAR(2000),
    extra_amount  NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (extra_amount >= 0),
    extra_hours   NUMERIC(7,2)  CHECK (extra_hours IS NULL OR extra_hours >= 0),
    status        VARCHAR(20)   NOT NULL DEFAULT 'PROPOSED' CHECK (status IN ('PROPOSED','APPROVED','REJECTED','WITHDRAWN')),
    decision_note VARCHAR(1000),
    decided_by    UUID          REFERENCES users(id) ON DELETE SET NULL,
    decided_at    TIMESTAMP,
    created_by    UUID          REFERENCES users(id),
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    version       BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_scope_changes PRIMARY KEY (id)
);
CREATE INDEX idx_cre_scope_job ON cre_scope_changes(job_id, created_at DESC);
