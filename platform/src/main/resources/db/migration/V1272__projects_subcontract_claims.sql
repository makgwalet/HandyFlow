-- V1272: subcontract management, pack 2. A subcontractor's claim against an order: cumulative amount complete per order line
-- (as claimed, and as certified by us), totals with retention, and the draft AP bill made from a certified claim.
CREATE TABLE IF NOT EXISTS project_subcontract_claims (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    project_id       UUID NOT NULL,
    order_id         UUID NOT NULL REFERENCES project_subcontract_orders(id),
    claim_number     INTEGER NOT NULL,
    period_end       DATE NOT NULL,
    status           VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','CERTIFIED','BILLED','CANCELLED')),
    claimed_gross    NUMERIC(15,2) NOT NULL DEFAULT 0,
    gross            NUMERIC(15,2) NOT NULL DEFAULT 0,
    retention        NUMERIC(15,2) NOT NULL DEFAULT 0,
    net              NUMERIC(15,2) NOT NULL DEFAULT 0,
    due              NUMERIC(15,2) NOT NULL DEFAULT 0,
    previous_net     NUMERIC(15,2) NOT NULL DEFAULT 0,
    vat_amount       NUMERIC(15,2),
    bill_id          UUID,
    bill_number      VARCHAR(60),
    notes            TEXT,
    compliance_override_reason TEXT,
    certified_by     UUID,
    certified_by_name VARCHAR(200),
    certified_at     TIMESTAMPTZ,
    version          BIGINT NOT NULL DEFAULT 0,
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_subcontract_claim_number UNIQUE (order_id, claim_number)
);
CREATE INDEX IF NOT EXISTS idx_subcontract_claims_project ON project_subcontract_claims (tenant_id, project_id);

CREATE TABLE IF NOT EXISTS project_subcontract_claim_lines (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    claim_id            UUID NOT NULL REFERENCES project_subcontract_claims(id) ON DELETE CASCADE,
    order_line_id       UUID NOT NULL,
    claimed_cumulative  NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (claimed_cumulative >= 0),
    certified_cumulative NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (certified_cumulative >= 0),
    CONSTRAINT uq_subcontract_claim_line UNIQUE (claim_id, order_line_id)
);
