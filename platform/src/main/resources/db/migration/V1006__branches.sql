-- Branches: each has its own number series for invoices and quotes, and people can be limited to some branches.
CREATE TABLE inv_branch (
    id         UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL,
    code       VARCHAR(6)   NOT NULL,
    name       VARCHAR(100) NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT pk_inv_branch PRIMARY KEY (id),
    CONSTRAINT uq_inv_branch_code UNIQUE (tenant_id, code)
);

CREATE TABLE inv_branch_user (
    tenant_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    user_id   UUID NOT NULL,
    CONSTRAINT pk_inv_branch_user PRIMARY KEY (tenant_id, branch_id, user_id),
    CONSTRAINT fk_inv_branch_user_branch FOREIGN KEY (branch_id) REFERENCES inv_branch(id) ON DELETE CASCADE
);
CREATE INDEX idx_inv_branch_user_user ON inv_branch_user(tenant_id, user_id);

ALTER TABLE invoices ADD COLUMN IF NOT EXISTS branch_id UUID;
ALTER TABLE quotes   ADD COLUMN IF NOT EXISTS branch_id UUID;
CREATE INDEX IF NOT EXISTS idx_invoices_branch ON invoices(tenant_id, branch_id);
CREATE INDEX IF NOT EXISTS idx_quotes_branch   ON quotes(tenant_id, branch_id);
