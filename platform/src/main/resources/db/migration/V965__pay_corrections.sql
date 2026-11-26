-- Corrections: pay an employee arrears or recover an overpayment, as pay items on later draft runs, with a reviewer's approval.
CREATE TABLE IF NOT EXISTS pay_corrections (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    pay_client_id     UUID NOT NULL REFERENCES pay_clients(id),
    pay_employee_id   UUID NOT NULL,
    employee_name     VARCHAR(200) NOT NULL,
    correction_number VARCHAR(20) NOT NULL,
    kind              VARCHAR(8) NOT NULL,                 -- ARREARS | RECOVERY
    total_amount      NUMERIC(15,2) NOT NULL,
    instalments       INT NOT NULL,
    reason            VARCHAR(500) NOT NULL,
    agreement_on_file BOOLEAN NOT NULL DEFAULT FALSE,      -- recovery: the employee agreed in writing
    status            VARCHAR(10) NOT NULL DEFAULT 'RAISED', -- RAISED | APPROVED | COMPLETED | REJECTED | CANCELLED
    raised_by         UUID,
    raised_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by        UUID,
    decided_at        TIMESTAMPTZ,
    decision_note     VARCHAR(500),
    version           BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_corrections_kind CHECK (kind IN ('ARREARS','RECOVERY')),
    CONSTRAINT ck_pay_corrections_status CHECK (status IN ('RAISED','APPROVED','COMPLETED','REJECTED','CANCELLED')),
    CONSTRAINT ck_pay_corrections_amount CHECK (total_amount > 0),
    CONSTRAINT ck_pay_corrections_instalments CHECK (instalments BETWEEN 1 AND 12),
    CONSTRAINT uq_pay_corrections_number UNIQUE (tenant_id, correction_number)
);
CREATE INDEX IF NOT EXISTS idx_pay_corrections_tenant ON pay_corrections (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_pay_corrections_employee ON pay_corrections (pay_employee_id);

CREATE TABLE IF NOT EXISTS pay_correction_instalments (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    correction_id  UUID NOT NULL REFERENCES pay_corrections(id) ON DELETE CASCADE,
    sequence       INT NOT NULL,
    amount         NUMERIC(15,2) NOT NULL,
    status         VARCHAR(8) NOT NULL DEFAULT 'PLANNED',   -- PLANNED | APPLIED
    pay_run_id     UUID REFERENCES pay_runs(id),
    applied_at     TIMESTAMPTZ,
    applied_by     UUID,
    version        BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_correction_instalments_status CHECK (status IN ('PLANNED','APPLIED')),
    CONSTRAINT uq_pay_correction_instalments UNIQUE (correction_id, sequence)
);
