-- V1091: branches (offices) for a practice with more than one location.
--
-- A branch is a way to organise clients and see how each office is doing. It does NOT limit who can see a client:
-- visibility still follows client assignment (ACCOUNTANT_ALL_CLIENTS / assigned clients). A client is in at most one
-- branch. A client with no branch is simply "no branch", so nothing changes for a single-office practice.
-- Re-runnable.

CREATE TABLE IF NOT EXISTS acc_branches (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    name       VARCHAR(120) NOT NULL,
    code       VARCHAR(10),
    city       VARCHAR(100),
    active     BOOLEAN NOT NULL DEFAULT true,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_acc_branches_name ON acc_branches (tenant_id, lower(name));
CREATE UNIQUE INDEX IF NOT EXISTS uq_acc_branches_code ON acc_branches (tenant_id, upper(code)) WHERE code IS NOT NULL;

ALTER TABLE acc_clients ADD COLUMN IF NOT EXISTS branch_id UUID REFERENCES acc_branches (id);
CREATE INDEX IF NOT EXISTS idx_acc_clients_branch ON acc_clients (tenant_id, branch_id) WHERE branch_id IS NOT NULL;
