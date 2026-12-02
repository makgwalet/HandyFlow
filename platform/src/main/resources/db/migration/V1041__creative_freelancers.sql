-- Freelancers: external people attached to one job, with an agreed rate. They are not HandyFlow users and have no login.
-- Their entries count towards the job's cost only once approved, at the rate agreed when approved.
CREATE TABLE cre_freelancers (
    id            UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    name          VARCHAR(255)  NOT NULL,
    skill         VARCHAR(100),
    rate_type     VARCHAR(10)   NOT NULL CHECK (rate_type IN ('HOURLY', 'DAILY')),
    rate          NUMERIC(12,2) NOT NULL CHECK (rate >= 0),
    currency      CHAR(3)       NOT NULL DEFAULT 'ZAR',
    exchange_rate NUMERIC(14,6),
    notes         VARCHAR(1000),
    created_by    UUID          REFERENCES users(id),
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    version       BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_freelancers PRIMARY KEY (id),
    CONSTRAINT ck_cre_freelancer_fx CHECK (currency = 'ZAR' OR (exchange_rate IS NOT NULL AND exchange_rate > 0))
);
CREATE INDEX idx_cre_freelancers_job ON cre_freelancers(job_id);
CREATE INDEX idx_cre_freelancers_tenant ON cre_freelancers(tenant_id);

CREATE TABLE cre_freelancer_entries (
    id            UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    freelancer_id UUID          NOT NULL REFERENCES cre_freelancers(id) ON DELETE CASCADE,
    job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    work_date     DATE          NOT NULL,
    units         NUMERIC(7,2)  NOT NULL CHECK (units > 0 AND units <= 1000),
    description   VARCHAR(500),
    billable      BOOLEAN       NOT NULL DEFAULT TRUE,
    approved      BOOLEAN       NOT NULL DEFAULT FALSE,
    approved_by   UUID          REFERENCES users(id),
    approved_at   TIMESTAMP,
    approved_rate NUMERIC(12,2),
    approved_fx   NUMERIC(14,6),
    created_by    UUID          REFERENCES users(id),
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP     NOT NULL DEFAULT NOW(),
    version       BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_freelancer_entries PRIMARY KEY (id),
    CONSTRAINT ck_cre_freelancer_entry_approved CHECK (approved = FALSE OR (approved_rate IS NOT NULL AND approved_fx IS NOT NULL))
);
CREATE INDEX idx_cre_freelancer_entries_freelancer ON cre_freelancer_entries(freelancer_id, work_date DESC);
CREATE INDEX idx_cre_freelancer_entries_job ON cre_freelancer_entries(tenant_id, job_id);

CREATE TABLE cre_freelancer_documents (
    id            UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    freelancer_id UUID          NOT NULL REFERENCES cre_freelancers(id) ON DELETE CASCADE,
    file_name     VARCHAR(255)  NOT NULL,
    storage_key   VARCHAR(500)  NOT NULL,
    file_size     BIGINT        NOT NULL,
    checksum      VARCHAR(64),
    uploaded_by   UUID          REFERENCES users(id),
    uploaded_at   TIMESTAMP     NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_cre_freelancer_documents PRIMARY KEY (id)
);
CREATE INDEX idx_cre_freelancer_documents_freelancer ON cre_freelancer_documents(freelancer_id);

-- Internal time: billable to the client or not.
ALTER TABLE cre_time_entries ADD COLUMN IF NOT EXISTS billable BOOLEAN NOT NULL DEFAULT TRUE;
