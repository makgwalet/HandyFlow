-- PR-9: bank statement import, debit order register, tenant screening records. Safe to run twice.

CREATE TABLE IF NOT EXISTS property_bank_imports (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    bank_account_id UUID,
    filename        VARCHAR(200),
    created_by      UUID,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    lines_total     INT NOT NULL DEFAULT 0,
    lines_duplicate INT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS property_bank_lines (
    id          UUID PRIMARY KEY,
    import_id   UUID NOT NULL REFERENCES property_bank_imports(id) ON DELETE CASCADE,
    tenant_id   UUID NOT NULL,
    line_no     INT NOT NULL,
    tx_date     DATE NOT NULL,
    description VARCHAR(300),
    reference   VARCHAR(200),
    amount      NUMERIC(14,2) NOT NULL,
    dedupe_key  VARCHAR(64) NOT NULL,
    status      VARCHAR(10) NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW','MATCHED','POSTED','IGNORED')),
    lease_id    UUID,
    confidence  VARCHAR(8),
    receipt_id  UUID,
    posted_at   TIMESTAMP,
    posted_by   UUID
);
CREATE INDEX IF NOT EXISTS idx_prop_bank_lines_import ON property_bank_lines (import_id, line_no);
CREATE INDEX IF NOT EXISTS idx_prop_bank_lines_tenant_status ON property_bank_lines (tenant_id, status);
-- The same bank line is never loaded twice for a tenant (date + amount + text + position among identical lines).
CREATE UNIQUE INDEX IF NOT EXISTS uq_prop_bank_lines_dedupe ON property_bank_lines (tenant_id, dedupe_key);

CREATE TABLE IF NOT EXISTS property_debit_orders (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    lease_id         UUID NOT NULL REFERENCES leases(id),
    holder_name      VARCHAR(150) NOT NULL,
    bank_name        VARCHAR(80),
    branch_code      VARCHAR(10) NOT NULL,
    account_number   TEXT NOT NULL,            -- encrypted
    account_type     VARCHAR(10) NOT NULL DEFAULT 'CURRENT' CHECK (account_type IN ('CURRENT','SAVINGS','TRANSMISSION')),
    collection_day   INT NOT NULL CHECK (collection_day BETWEEN 1 AND 31),
    mandate_signed_on DATE NOT NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED','CANCELLED')),
    created_by       UUID,
    created_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_prop_debit_active ON property_debit_orders (lease_id) WHERE status IN ('ACTIVE','SUSPENDED');
CREATE INDEX IF NOT EXISTS idx_prop_debit_tenant ON property_debit_orders (tenant_id, status);

CREATE TABLE IF NOT EXISTS property_screenings (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    lease_id       UUID,
    applicant_name VARCHAR(150) NOT NULL,
    provider       VARCHAR(80),
    score          INT CHECK (score BETWEEN 0 AND 1000),
    report_ref     VARCHAR(200),
    notes          VARCHAR(1000),
    status         VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PASSED','FAILED','WAIVED')),
    decided_by     UUID,
    decided_at     TIMESTAMP,
    created_by     UUID,
    created_at     TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_prop_screen_tenant ON property_screenings (tenant_id, status, created_at DESC);
