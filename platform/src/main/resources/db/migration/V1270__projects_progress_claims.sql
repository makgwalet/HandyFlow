-- V1270: progress claims (audit D1, phase 6). Contract lines (schedule of values), claims, and each claim's cumulative amount per line.
-- A claim's figures are saved on the claim (gross, retention, net, due) so a submitted claim never changes when later data does.
CREATE TABLE IF NOT EXISTS project_contract_lines (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    project_id      UUID NOT NULL,
    line_number     INTEGER NOT NULL,
    description     VARCHAR(300) NOT NULL,
    amount          NUMERIC(15,2) NOT NULL CHECK (amount >= 0),
    change_order_id UUID,
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_contract_line_number UNIQUE (project_id, line_number)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_contract_line_change_order ON project_contract_lines (change_order_id) WHERE change_order_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_contract_lines_project ON project_contract_lines (tenant_id, project_id);

CREATE TABLE IF NOT EXISTS project_claims (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    project_id        UUID NOT NULL,
    claim_number      INTEGER NOT NULL,
    period_end        DATE NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','CANCELLED')),
    retention_pct     NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (retention_pct >= 0 AND retention_pct <= 100),
    gross_to_date     NUMERIC(15,2) NOT NULL DEFAULT 0,
    retention_to_date NUMERIC(15,2) NOT NULL DEFAULT 0,
    net_to_date       NUMERIC(15,2) NOT NULL DEFAULT 0,
    amount_due        NUMERIC(15,2) NOT NULL DEFAULT 0,
    notes             TEXT,
    created_by        UUID,
    created_by_name   VARCHAR(200),
    submitted_at      TIMESTAMPTZ,
    cancelled_at      TIMESTAMPTZ,
    version           BIGINT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_claim_number UNIQUE (project_id, claim_number)
);
CREATE INDEX IF NOT EXISTS idx_claims_project ON project_claims (tenant_id, project_id);

CREATE TABLE IF NOT EXISTS project_claim_lines (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    claim_id          UUID NOT NULL REFERENCES project_claims(id) ON DELETE CASCADE,
    contract_line_id  UUID NOT NULL REFERENCES project_contract_lines(id),
    cumulative_amount NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (cumulative_amount >= 0),
    CONSTRAINT uq_claim_line UNIQUE (claim_id, contract_line_id)
);
CREATE INDEX IF NOT EXISTS idx_claim_lines_contract_line ON project_claim_lines (contract_line_id);
