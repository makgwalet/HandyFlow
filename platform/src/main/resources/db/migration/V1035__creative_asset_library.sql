-- Asset library: a named asset with immutable, numbered versions of its file.
CREATE TABLE cre_assets (
    id              UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name            VARCHAR(255) NOT NULL,
    description     VARCHAR(2000),
    kind            VARCHAR(20)  NOT NULL CHECK (kind IN ('IMAGE','VIDEO','DOCUMENT')),
    tags            VARCHAR(500),
    job_id          UUID         REFERENCES cre_jobs(id) ON DELETE SET NULL,
    customer_id     UUID,
    current_version INT          NOT NULL DEFAULT 1,
    created_by      UUID         REFERENCES users(id),
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    deleted_at      TIMESTAMP,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_assets PRIMARY KEY (id)
);
CREATE INDEX idx_cre_assets_tenant ON cre_assets(tenant_id, updated_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_cre_assets_job ON cre_assets(job_id) WHERE job_id IS NOT NULL;

CREATE TABLE cre_asset_versions (
    id             UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    asset_id       UUID         NOT NULL REFERENCES cre_assets(id) ON DELETE CASCADE,
    version_number INT          NOT NULL CHECK (version_number > 0),
    storage_key    VARCHAR(500) NOT NULL,
    checksum       VARCHAR(64)  NOT NULL,
    file_name      VARCHAR(255) NOT NULL,
    content_type   VARCHAR(100) NOT NULL,
    file_size      BIGINT       NOT NULL CHECK (file_size > 0),
    note           VARCHAR(1000),
    uploaded_by    UUID         REFERENCES users(id),
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_cre_asset_versions PRIMARY KEY (id),
    CONSTRAINT uq_cre_asset_version UNIQUE (asset_id, version_number)
);
