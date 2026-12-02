-- Job templates: a reusable plan (stages and tasks with estimates and day offsets) that can be applied to a job.
CREATE TABLE cre_job_templates (
    id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name        VARCHAR(255) NOT NULL,
    job_type    VARCHAR(50),
    description VARCHAR(2000),
    created_by  UUID         REFERENCES users(id),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_job_templates PRIMARY KEY (id)
);
CREATE INDEX idx_cre_job_templates_tenant ON cre_job_templates(tenant_id, name);

CREATE TABLE cre_template_items (
    id              UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    template_id     UUID          NOT NULL REFERENCES cre_job_templates(id) ON DELETE CASCADE,
    stage           VARCHAR(255),
    title           VARCHAR(255)  NOT NULL,
    estimated_hours NUMERIC(7,2)  CHECK (estimated_hours IS NULL OR estimated_hours > 0),
    day_offset      INT           CHECK (day_offset IS NULL OR day_offset BETWEEN 0 AND 730),
    sort_order      INT           NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_template_items PRIMARY KEY (id)
);
CREATE INDEX idx_cre_template_items_template ON cre_template_items(template_id, sort_order);
