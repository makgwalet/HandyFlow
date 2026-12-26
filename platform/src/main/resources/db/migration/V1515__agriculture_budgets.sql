-- V1515: Agriculture budgets for a season, compared with what actually happened.
-- Design: docs/agriculture/AGRICULTURE-BUDGETS-2026-12-26.md.
--
-- Nothing changes for anyone on the day this runs: the new permission is registered but granted to NO role. An owner gives it to the
-- roles that set budgets. AGRICULTURE_BUDGET_MANAGE: create a season budget, write its lines, approve it, revise it, delete a draft.
-- Seeing a budget with its actuals needs AGRICULTURE_FINANCE and INVOICE_READ, exactly like the farm's Profitability screen, because
-- the actuals include revenue.
-- Actuals are never stored: they are computed from the same figures as the Profitability screen each time a budget is opened.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'AGRICULTURE_BUDGET_MANAGE', 'Season budgets: create, write the lines, approve, revise, delete a draft', false, 'agriculture', 'budget', 'MANAGE', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

CREATE TABLE IF NOT EXISTS ag_budgets (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    farm_id          UUID         NOT NULL,
    season_id        UUID         NOT NULL,
    name             VARCHAR(200) NOT NULL,
    revision         INTEGER      NOT NULL DEFAULT 1 CHECK (revision >= 1),
    status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','APPROVED','SUPERSEDED')),
    notes            VARCHAR(1000),
    prepared_by      UUID,
    prepared_by_name VARCHAR(255),
    approved_by      UUID,
    approved_by_name VARCHAR(255),
    approved_at      TIMESTAMPTZ,
    created_by       UUID,
    created_by_name  VARCHAR(255),
    updated_by       UUID,
    updated_by_name  VARCHAR(255),
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    version          BIGINT
);
CREATE INDEX IF NOT EXISTS ix_ag_budgets_farm ON ag_budgets (tenant_id, farm_id, season_id);
-- one draft and one approved budget per season at a time (older ones are SUPERSEDED)
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_one_draft ON ag_budgets (tenant_id, season_id) WHERE status = 'DRAFT';
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budgets_one_approved ON ag_budgets (tenant_id, season_id) WHERE status = 'APPROVED';

CREATE TABLE IF NOT EXISTS ag_budget_lines (
    id            UUID PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    budget_id     UUID          NOT NULL REFERENCES ag_budgets (id),
    enterprise_id UUID,
    category      VARCHAR(20)   NOT NULL CHECK (category IN ('REVENUE','RECORDED_COSTS','LABOUR','EQUIPMENT','FUEL','OTHER_DIRECT')),
    amount        NUMERIC(14,2) NOT NULL CHECK (amount >= 0),
    created_at    TIMESTAMPTZ   NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_ag_budget_lines_budget ON ag_budget_lines (tenant_id, budget_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_budget_lines_one
    ON ag_budget_lines (budget_id, COALESCE(enterprise_id, '00000000-0000-0000-0000-000000000000'::uuid), category);
