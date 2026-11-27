-- Leave: leave types per client, balance adjustments, and leave requests. The bureau keeps its own; it does not use the hr module.
CREATE TABLE IF NOT EXISTS pay_leave_types (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    pay_client_id  UUID NOT NULL REFERENCES pay_clients(id),
    code           VARCHAR(20) NOT NULL,
    name           VARCHAR(60) NOT NULL,
    days_per_year  NUMERIC(5,2) NOT NULL,
    paid           BOOLEAN NOT NULL DEFAULT TRUE,
    version        BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_leave_types_days CHECK (days_per_year >= 0 AND days_per_year <= 60),
    CONSTRAINT uq_pay_leave_types UNIQUE (pay_client_id, code)
);

CREATE TABLE IF NOT EXISTS pay_leave_adjustments (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    pay_client_id   UUID NOT NULL REFERENCES pay_clients(id),
    pay_employee_id UUID NOT NULL,
    leave_type_id   UUID NOT NULL REFERENCES pay_leave_types(id),
    days            NUMERIC(6,2) NOT NULL,
    reason          VARCHAR(500) NOT NULL,
    effective_on    DATE NOT NULL,
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_pay_leave_adjustments_days CHECK (days <> 0)
);
CREATE INDEX IF NOT EXISTS idx_pay_leave_adjustments_employee ON pay_leave_adjustments (pay_employee_id, leave_type_id);

CREATE TABLE IF NOT EXISTS pay_leave_requests (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    pay_client_id   UUID NOT NULL REFERENCES pay_clients(id),
    pay_employee_id UUID NOT NULL,
    employee_name   VARCHAR(200) NOT NULL,
    leave_type_id   UUID NOT NULL REFERENCES pay_leave_types(id),
    leave_type_name VARCHAR(60) NOT NULL,
    start_date      DATE NOT NULL,
    end_date        DATE NOT NULL,
    days            NUMERIC(5,2) NOT NULL,
    status          VARCHAR(10) NOT NULL DEFAULT 'REQUESTED',   -- REQUESTED | APPROVED | REJECTED | CANCELLED
    source          VARCHAR(6) NOT NULL,                        -- BUREAU | PORTAL
    note            VARCHAR(500),
    over_balance    BOOLEAN NOT NULL DEFAULT FALSE,
    requested_by    UUID,
    requested_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_note   VARCHAR(500),
    version         BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_leave_requests_dates CHECK (end_date >= start_date),
    CONSTRAINT ck_pay_leave_requests_days CHECK (days > 0),
    CONSTRAINT ck_pay_leave_requests_status CHECK (status IN ('REQUESTED','APPROVED','REJECTED','CANCELLED')),
    CONSTRAINT ck_pay_leave_requests_source CHECK (source IN ('BUREAU','PORTAL'))
);
CREATE INDEX IF NOT EXISTS idx_pay_leave_requests_tenant ON pay_leave_requests (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_pay_leave_requests_employee ON pay_leave_requests (pay_employee_id, leave_type_id);
