-- Enquiries: a prospective piece of work before it becomes a job. Structured briefs: what the client asked for, in fields rather than free text.
CREATE TABLE cre_enquiries (
    id            UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    customer_id   UUID         REFERENCES customers(id) ON DELETE SET NULL,
    contact_name  VARCHAR(255) NOT NULL,
    contact_email VARCHAR(255),
    contact_phone VARCHAR(50),
    subject       VARCHAR(255) NOT NULL,
    job_type      VARCHAR(50)  NOT NULL DEFAULT 'OTHER',
    message       TEXT,
    source        VARCHAR(50),
    status        VARCHAR(20)  NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW','CONVERTED','LOST')),
    lost_reason   TEXT,
    job_id        UUID         REFERENCES cre_jobs(id) ON DELETE SET NULL,
    created_by    UUID         REFERENCES users(id),
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    deleted_at    TIMESTAMP,
    version       BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_enquiries PRIMARY KEY (id)
);
CREATE INDEX idx_cre_enquiries_tenant ON cre_enquiries(tenant_id, status) WHERE deleted_at IS NULL;

CREATE TABLE cre_job_briefs (
    job_id          UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    objectives      TEXT,
    target_audience TEXT,
    key_message     TEXT,
    tone            TEXT,
    deliverables    TEXT,
    reference_notes TEXT,
    constraints     TEXT,
    approver_name   VARCHAR(255),
    approver_email  VARCHAR(255),
    updated_by      UUID         REFERENCES users(id),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_job_briefs PRIMARY KEY (job_id)
);
