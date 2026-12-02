-- Retainers: a monthly agreement with a customer. Jobs can be linked to a retainer; time on them counts against its included hours.
CREATE TABLE cre_retainers (
    id             UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id      UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    customer_id    UUID          NOT NULL,
    client_name    VARCHAR(255)  NOT NULL,
    title          VARCHAR(255)  NOT NULL,
    monthly_fee    NUMERIC(12,2) NOT NULL CHECK (monthly_fee >= 0),
    included_hours NUMERIC(7,2)  CHECK (included_hours IS NULL OR included_hours >= 0),
    overage_rate   NUMERIC(10,2) CHECK (overage_rate IS NULL OR overage_rate >= 0),
    start_date     DATE          NOT NULL,
    end_date       DATE,
    notes          VARCHAR(2000),
    created_by     UUID          REFERENCES users(id),
    created_at     TIMESTAMP     NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP     NOT NULL DEFAULT NOW(),
    version        BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT pk_cre_retainers PRIMARY KEY (id),
    CONSTRAINT ck_cre_retainer_dates CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX idx_cre_retainers_tenant ON cre_retainers(tenant_id, created_at DESC);

ALTER TABLE cre_jobs ADD COLUMN IF NOT EXISTS retainer_id UUID REFERENCES cre_retainers(id) ON DELETE SET NULL;
CREATE INDEX idx_cre_jobs_retainer ON cre_jobs(retainer_id) WHERE retainer_id IS NOT NULL;

-- One row per retainer per month that has been invoiced. The unique key is what stops a month being billed twice.
CREATE TABLE cre_retainer_periods (
    id              UUID          NOT NULL DEFAULT gen_random_uuid(),
    tenant_id       UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    retainer_id     UUID          NOT NULL REFERENCES cre_retainers(id) ON DELETE CASCADE,
    period          DATE          NOT NULL,
    fee             NUMERIC(12,2) NOT NULL,
    included_hours  NUMERIC(7,2),
    hours_used      NUMERIC(9,2)  NOT NULL,
    overage_hours   NUMERIC(9,2)  NOT NULL,
    overage_amount  NUMERIC(12,2) NOT NULL,
    invoice_id      UUID          NOT NULL,
    invoice_number  VARCHAR(50),
    billed_by       UUID          REFERENCES users(id),
    billed_at       TIMESTAMP     NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_cre_retainer_periods PRIMARY KEY (id),
    CONSTRAINT uq_cre_retainer_period UNIQUE (retainer_id, period)
);
