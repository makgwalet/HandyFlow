-- V1271: subcontract management, pack 1 (audit gap "subcontractor management"). Design: PROJECTS-SUBCONTRACT-DESIGN.md.
-- Packages (parts of the work to sublet), subcontract orders (a package awarded to one supplier) and their lines.
-- An issued order commits its amount on the project's budget line; committed/commit_seq work as on purchase orders (V1268).
CREATE TABLE IF NOT EXISTS project_subcontract_packages (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    project_id     UUID NOT NULL,
    package_number INTEGER NOT NULL,
    name           VARCHAR(200) NOT NULL,
    scope          TEXT,
    budget_line_id UUID,
    budget_amount  NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (budget_amount >= 0),
    status         VARCHAR(12) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','AWARDED','CLOSED')),
    version        BIGINT NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_subcontract_package_number UNIQUE (project_id, package_number)
);
CREATE INDEX IF NOT EXISTS idx_subcontract_packages_project ON project_subcontract_packages (tenant_id, project_id);

CREATE TABLE IF NOT EXISTS project_subcontract_orders (
    id                       UUID PRIMARY KEY,
    tenant_id                UUID NOT NULL,
    project_id               UUID NOT NULL,
    package_id               UUID NOT NULL REFERENCES project_subcontract_packages(id),
    order_number             INTEGER NOT NULL,
    supplier_id              UUID NOT NULL,
    supplier_name            VARCHAR(200) NOT NULL,
    budget_line_id           UUID,
    amount                   NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (amount >= 0),
    retention_pct            NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (retention_pct >= 0 AND retention_pct <= 100),
    start_date               DATE,
    end_date                 DATE,
    status                   VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ISSUED','COMPLETE','CANCELLED')),
    committed                NUMERIC(15,2) NOT NULL DEFAULT 0,
    commit_seq               INTEGER NOT NULL DEFAULT 0,
    compliance_override_reason TEXT,
    override_by              UUID,
    override_by_name         VARCHAR(200),
    issued_at                TIMESTAMPTZ,
    cancelled_at             TIMESTAMPTZ,
    created_by               UUID,
    created_by_name          VARCHAR(200),
    version                  BIGINT NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_subcontract_order_number UNIQUE (project_id, order_number)
);
CREATE INDEX IF NOT EXISTS idx_subcontract_orders_project ON project_subcontract_orders (tenant_id, project_id);
CREATE INDEX IF NOT EXISTS idx_subcontract_orders_supplier ON project_subcontract_orders (tenant_id, supplier_id);

CREATE TABLE IF NOT EXISTS project_subcontract_order_lines (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    order_id    UUID NOT NULL REFERENCES project_subcontract_orders(id) ON DELETE CASCADE,
    line_number INTEGER NOT NULL,
    description VARCHAR(300) NOT NULL,
    amount      NUMERIC(15,2) NOT NULL CHECK (amount >= 0),
    CONSTRAINT uq_subcontract_order_line UNIQUE (order_id, line_number)
);
