-- Client input collection: one submission per client per pay period, with lines the consultant accepts or rejects.
CREATE TABLE IF NOT EXISTS pay_input_periods (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    pay_client_id  UUID NOT NULL REFERENCES pay_clients(id),
    period_start   DATE NOT NULL,
    period_end     DATE NOT NULL,
    pay_date       DATE NOT NULL,
    cutoff_date    DATE,                       -- pay date minus the client's inputs SLA days; null = no cut-off
    status         VARCHAR(12) NOT NULL DEFAULT 'OPEN',
    notes          VARCHAR(1000),
    submitted_at   TIMESTAMPTZ,
    submitted_by   UUID,                       -- portal user
    opened_by      UUID,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    version        BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_input_periods_status CHECK (status IN ('OPEN','SUBMITTED','CLOSED')),
    CONSTRAINT ck_pay_input_periods_dates CHECK (period_end >= period_start),
    CONSTRAINT uq_pay_input_periods UNIQUE (pay_client_id, period_start, period_end)
);
CREATE INDEX IF NOT EXISTS idx_pay_input_periods_tenant ON pay_input_periods (tenant_id, status);

CREATE TABLE IF NOT EXISTS pay_input_lines (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL,
    period_id            UUID NOT NULL REFERENCES pay_input_periods(id) ON DELETE CASCADE,
    line_type            VARCHAR(14) NOT NULL,
    status               VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    employee_id          UUID,
    component_id         UUID,
    amount               NUMERIC(14,2),
    first_name           VARCHAR(100),
    last_name            VARCHAR(100),
    id_number            VARCHAR(20),
    tax_number           VARCHAR(20),
    start_date           DATE,
    end_date             DATE,
    gross_salary         NUMERIC(14,2),
    bank_name            VARCHAR(100),
    bank_account_number  VARCHAR(40),
    bank_branch_code     VARCHAR(20),
    note                 VARCHAR(200),
    decided_by           UUID,
    decided_at           TIMESTAMPTZ,
    reject_reason        VARCHAR(300),
    applied_note         VARCHAR(300),         -- what accepting did, for example the new employee number
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_input_lines_type CHECK (line_type IN ('VARIABLE_PAY','STARTER','LEAVER','CHANGE')),
    CONSTRAINT ck_pay_input_lines_status CHECK (status IN ('PENDING','ACCEPTED','REJECTED'))
);
CREATE INDEX IF NOT EXISTS idx_pay_input_lines_period ON pay_input_lines (period_id);
