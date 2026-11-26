-- Payment tracking: where each run's bank file is (made, sent to the bank, paid) and payments the bank returned.
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS payment_status VARCHAR(8) NOT NULL DEFAULT 'MADE';
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS sent_at TIMESTAMPTZ;
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS sent_by UUID;
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS paid_at TIMESTAMPTZ;
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS paid_by UUID;
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS paid_on DATE;
ALTER TABLE pay_bank_files ADD COLUMN IF NOT EXISTS bank_reference VARCHAR(60);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pay_bank_files_payment_status') THEN
        ALTER TABLE pay_bank_files ADD CONSTRAINT ck_pay_bank_files_payment_status CHECK (payment_status IN ('MADE','SENT','PAID'));
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS pay_payment_returns (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    pay_run_id        UUID NOT NULL REFERENCES pay_runs(id),
    bank_file_id      UUID NOT NULL REFERENCES pay_bank_files(id),
    pay_employee_id   UUID NOT NULL,
    employee_name     VARCHAR(200) NOT NULL,
    amount            NUMERIC(15,2) NOT NULL,
    reason            VARCHAR(500) NOT NULL,
    status            VARCHAR(8) NOT NULL DEFAULT 'RETURNED',   -- RETURNED | REPAID
    returned_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    returned_by       UUID,
    repaid_on         DATE,
    repaid_at         TIMESTAMPTZ,
    repaid_by         UUID,
    repaid_reference  VARCHAR(60),
    version           BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_payment_returns_status CHECK (status IN ('RETURNED','REPAID'))
);
CREATE INDEX IF NOT EXISTS idx_pay_payment_returns_tenant ON pay_payment_returns (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_pay_payment_returns_run ON pay_payment_returns (pay_run_id);
-- One unresolved return per employee per run.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pay_payment_returns_open ON pay_payment_returns (pay_run_id, pay_employee_id) WHERE status = 'RETURNED';
