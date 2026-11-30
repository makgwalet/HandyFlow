-- V1011: bulk billing runs: one invoice per chosen customer from a single template. The run key makes a retry or double click harmless.
CREATE TABLE IF NOT EXISTS inv_billing_run (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    run_key     UUID         NOT NULL,
    title       VARCHAR(255) NOT NULL,
    issue       BOOLEAN      NOT NULL DEFAULT FALSE,
    requested   INT          NOT NULL,
    created     INT          NOT NULL DEFAULT 0,
    issued      INT          NOT NULL DEFAULT 0,
    held        INT          NOT NULL DEFAULT 0,
    failed      INT          NOT NULL DEFAULT 0,
    created_by  UUID,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    finished_at TIMESTAMPTZ,
    UNIQUE (tenant_id, run_key)
);

CREATE TABLE IF NOT EXISTS inv_billing_run_item (
    run_id      UUID         NOT NULL REFERENCES inv_billing_run (id) ON DELETE CASCADE,
    customer_id UUID         NOT NULL,
    invoice_id  UUID,
    status      VARCHAR(20)  NOT NULL,   -- DRAFT, ISSUED, HELD, FAILED
    error       VARCHAR(300),
    PRIMARY KEY (run_id, customer_id)
);
