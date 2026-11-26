-- Exception workspace: run-review findings kept per run, so a consultant can explain a warning and the reviewer can see why.
CREATE TABLE IF NOT EXISTS pay_run_exceptions (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    pay_run_id       UUID NOT NULL REFERENCES pay_runs(id),
    pay_client_id    UUID NOT NULL REFERENCES pay_clients(id),
    stage            VARCHAR(10) NOT NULL,        -- PREFLIGHT (draft run) | VARIANCE (calculated run)
    severity         VARCHAR(5)  NOT NULL,        -- BLOCK | WARN
    code             VARCHAR(40) NOT NULL,
    employee_id      UUID,
    employee_key     UUID NOT NULL,               -- employee_id, or the nil UUID when the finding is about the whole run
    employee_name    VARCHAR(200),
    message          VARCHAR(1000) NOT NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'OPEN',   -- OPEN | EXPLAINED | CLEARED
    note             VARCHAR(1000),
    explained_by     UUID,
    explained_by_name VARCHAR(200),
    explained_at     TIMESTAMPTZ,
    first_seen_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    cleared_at       TIMESTAMPTZ,
    version          BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_run_exceptions_stage CHECK (stage IN ('PREFLIGHT','VARIANCE')),
    CONSTRAINT ck_pay_run_exceptions_severity CHECK (severity IN ('BLOCK','WARN')),
    CONSTRAINT ck_pay_run_exceptions_status CHECK (status IN ('OPEN','EXPLAINED','CLEARED')),
    CONSTRAINT uq_pay_run_exceptions UNIQUE (pay_run_id, code, employee_key)
);
CREATE INDEX IF NOT EXISTS idx_pay_run_exceptions_tenant ON pay_run_exceptions (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_pay_run_exceptions_run ON pay_run_exceptions (pay_run_id);
