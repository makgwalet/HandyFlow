-- V1273: subcontract management, pack 3. Contra-charges (deductions on a claim, e.g. damage or attendance) and releases of retention held.
ALTER TABLE project_subcontract_claims ADD COLUMN IF NOT EXISTS contra NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (contra >= 0);

CREATE TABLE IF NOT EXISTS project_subcontract_contra_charges (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    claim_id    UUID NOT NULL REFERENCES project_subcontract_claims(id) ON DELETE CASCADE,
    description VARCHAR(300) NOT NULL,
    amount      NUMERIC(15,2) NOT NULL CHECK (amount > 0)
);
CREATE INDEX IF NOT EXISTS idx_subcontract_contra_claim ON project_subcontract_contra_charges (claim_id);

-- A release pays out part of the retention held on an order. It is made together with its draft AP bill.
CREATE TABLE IF NOT EXISTS project_subcontract_retention_releases (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    project_id      UUID NOT NULL,
    order_id        UUID NOT NULL REFERENCES project_subcontract_orders(id),
    release_number  INTEGER NOT NULL,
    amount          NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    vat_amount      NUMERIC(15,2),
    release_date    DATE NOT NULL,
    reason          VARCHAR(500) NOT NULL,
    bill_id         UUID,
    bill_number     VARCHAR(60),
    created_by      UUID,
    created_by_name VARCHAR(200),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_subcontract_release_number UNIQUE (order_id, release_number)
);
