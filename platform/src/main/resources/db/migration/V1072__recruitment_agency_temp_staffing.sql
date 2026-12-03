-- Recruitment Agency Phase 7a: temp staffing. A candidate placed with a client at an hourly rate, and the weekly timesheets that
-- (once approved) say what to pay the temp and what to bill the client. Invoicing from approved hours comes in a later migration.
CREATE TABLE reca_temp_assignments (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID          NOT NULL,
    client_id             UUID          NOT NULL REFERENCES reca_agency_clients(id),
    candidate_id          UUID          NOT NULL REFERENCES reca_candidates(id),
    role_title            VARCHAR(150)  NOT NULL,
    start_date            DATE          NOT NULL,
    end_date              DATE,
    pay_rate              NUMERIC(10,2) NOT NULL CHECK (pay_rate >= 0),
    bill_rate             NUMERIC(10,2) NOT NULL CHECK (bill_rate > 0),
    overtime_after_hours  NUMERIC(5,2)  NOT NULL DEFAULT 45 CHECK (overtime_after_hours > 0 AND overtime_after_hours <= 168),
    overtime_pay_mult     NUMERIC(4,2)  NOT NULL DEFAULT 1.5 CHECK (overtime_pay_mult >= 1 AND overtime_pay_mult <= 3),
    overtime_bill_mult    NUMERIC(4,2)  NOT NULL DEFAULT 1.5 CHECK (overtime_bill_mult >= 1 AND overtime_bill_mult <= 3),
    status                VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    notes                 VARCHAR(1000),
    created_by_name       VARCHAR(200),
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version               BIGINT        NOT NULL DEFAULT 0,
    CHECK (status IN ('ACTIVE','ENDED')),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX idx_reca_temp_assign_tenant ON reca_temp_assignments (tenant_id, status);
CREATE INDEX idx_reca_temp_assign_candidate ON reca_temp_assignments (candidate_id);
CREATE INDEX idx_reca_temp_assign_client ON reca_temp_assignments (client_id);

CREATE TABLE reca_timesheets (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    assignment_id    UUID          NOT NULL REFERENCES reca_temp_assignments(id),
    week_start       DATE          NOT NULL,
    hours_mon        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_mon BETWEEN 0 AND 24),
    hours_tue        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_tue BETWEEN 0 AND 24),
    hours_wed        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_wed BETWEEN 0 AND 24),
    hours_thu        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_thu BETWEEN 0 AND 24),
    hours_fri        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_fri BETWEEN 0 AND 24),
    hours_sat        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_sat BETWEEN 0 AND 24),
    hours_sun        NUMERIC(4,2)  NOT NULL DEFAULT 0 CHECK (hours_sun BETWEEN 0 AND 24),
    status           VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    notes            VARCHAR(500),
    submitted_at     TIMESTAMPTZ,
    decided_by_name  VARCHAR(200),
    decided_at       TIMESTAMPTZ,
    reject_reason    VARCHAR(500),
    -- worked out and frozen when approved, so changing a rate later never rewrites an approved week
    regular_hours    NUMERIC(6,2),
    overtime_hours   NUMERIC(6,2),
    pay_amount       NUMERIC(12,2),
    bill_amount      NUMERIC(12,2),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          BIGINT        NOT NULL DEFAULT 0,
    CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','REJECTED')),
    CONSTRAINT uq_reca_timesheet_week UNIQUE (assignment_id, week_start)
);
CREATE INDEX idx_reca_timesheets_tenant_status ON reca_timesheets (tenant_id, status);
