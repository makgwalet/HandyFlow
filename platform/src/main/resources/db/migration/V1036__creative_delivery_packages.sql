-- Delivery packages: a set of final files shared with a client through an expiring link.
CREATE TABLE cre_delivery_packages (
    id                 UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    job_id             UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE,
    title              VARCHAR(255) NOT NULL,
    message            VARCHAR(2000),
    token              VARCHAR(64)  NOT NULL,
    expires_at         TIMESTAMP    NOT NULL,
    revoked_at         TIMESTAMP,
    recipient_name     VARCHAR(255),
    recipient_email    VARCHAR(255),
    sent_at            TIMESTAMP,
    download_count     INT          NOT NULL DEFAULT 0,
    last_downloaded_at TIMESTAMP,
    created_by         UUID         REFERENCES users(id),
    created_at         TIMESTAMP    NOT NULL DEFAULT NOW(),
    version            BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_delivery_packages PRIMARY KEY (id),
    CONSTRAINT uq_cre_delivery_token UNIQUE (token)
);
CREATE INDEX idx_cre_delivery_job ON cre_delivery_packages(job_id, created_at DESC);

-- Each item pins one file as it was when the package was made (a job deliverable or one version of a library asset); both are never changed.
CREATE TABLE cre_delivery_items (
    id             UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    package_id     UUID         NOT NULL REFERENCES cre_delivery_packages(id) ON DELETE CASCADE,
    deliverable_id UUID,
    asset_id       UUID,
    asset_version  INT,
    storage_key    VARCHAR(500) NOT NULL,
    file_name      VARCHAR(255) NOT NULL,
    file_size      BIGINT       NOT NULL,
    checksum       VARCHAR(64),
    sort_order     INT          NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_delivery_items PRIMARY KEY (id),
    CONSTRAINT ck_cre_delivery_item_source CHECK (
        (deliverable_id IS NOT NULL AND asset_id IS NULL AND asset_version IS NULL)
        OR (deliverable_id IS NULL AND asset_id IS NOT NULL AND asset_version IS NOT NULL))
);
CREATE INDEX idx_cre_delivery_items_pkg ON cre_delivery_items(package_id, sort_order);
