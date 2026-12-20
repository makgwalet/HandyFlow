-- INS-8: second-person approval of cancelling a policy and lowering a sum insured, and the contractor certificates register.

-- 1. Two more switches. Both off, so nothing changes for anyone until an administrator turns them on.
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS approve_cancel    BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS approve_lower_sum BOOLEAN NOT NULL DEFAULT FALSE;

-- 2. Requests waiting for, or already given, a second person's decision.
CREATE TABLE IF NOT EXISTS ins_approvals (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    policy_id        UUID NOT NULL REFERENCES ins_policies (id) ON DELETE CASCADE,
    line_of_business VARCHAR(40) NOT NULL,
    kind             VARCHAR(12) NOT NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    base_sum         NUMERIC(15,2),                 -- the sum insured when it was asked (LOWER_SUM)
    new_sum          NUMERIC(15,2),                 -- the sum asked for (LOWER_SUM)
    cancelled_date   DATE,                          -- CANCEL
    reason           VARCHAR(500),
    requested_by     UUID,
    requested_name   VARCHAR(200),
    requested_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by       UUID,
    decided_name     VARCHAR(200),
    decided_at       TIMESTAMPTZ,
    decision_note    VARCHAR(500),
    CONSTRAINT ck_ins_approvals_kind   CHECK (kind IN ('CANCEL', 'LOWER_SUM')),
    CONSTRAINT ck_ins_approvals_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT ck_ins_approvals_sums   CHECK ((base_sum IS NULL OR base_sum >= 0) AND (new_sum IS NULL OR new_sum >= 0)),
    CONSTRAINT ck_ins_approvals_lower  CHECK (kind <> 'LOWER_SUM' OR (new_sum IS NOT NULL AND base_sum IS NOT NULL AND new_sum < base_sum))
);
CREATE INDEX IF NOT EXISTS idx_ins_approvals_status ON ins_approvals (tenant_id, status, requested_at DESC);
-- One open request of each kind per policy.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ins_approvals_open ON ins_approvals (tenant_id, policy_id, kind) WHERE status = 'PENDING';

-- 3. Certificates held for contractors and suppliers.
CREATE TABLE IF NOT EXISTS ins_certificates (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    contractor_name  VARCHAR(200) NOT NULL,
    contact          VARCHAR(200),
    cert_type        VARCHAR(30) NOT NULL,
    insurer_name     VARCHAR(200),
    policy_number    VARCHAR(100),
    cover_amount     NUMERIC(15,2),
    valid_from       DATE,
    expiry_date      DATE NOT NULL,
    notes            VARCHAR(1000),
    file_name        VARCHAR(255),
    content_type     VARCHAR(150),
    size_bytes       BIGINT,
    storage_key      VARCHAR(500),
    created_by       UUID,
    created_name     VARCHAR(200),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_cert_type   CHECK (cert_type IN ('PUBLIC_LIABILITY', 'COID', 'PROFESSIONAL_INDEMNITY', 'CONTRACT_WORKS', 'MOTOR', 'OTHER')),
    CONSTRAINT ck_ins_cert_amount CHECK (cover_amount IS NULL OR cover_amount >= 0),
    CONSTRAINT ck_ins_cert_dates  CHECK (valid_from IS NULL OR expiry_date >= valid_from)
);
CREATE INDEX IF NOT EXISTS idx_ins_cert_expiry ON ins_certificates (tenant_id, expiry_date);
