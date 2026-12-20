-- PR-11: agency owners, owner expenses, owner statements, trust summary. Safe to run twice.

CREATE TABLE IF NOT EXISTS property_owners (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    name            VARCHAR(150) NOT NULL,
    email           VARCHAR(200),
    phone           VARCHAR(30),
    address         VARCHAR(300),
    vat_number      VARCHAR(20),
    bank_name       VARCHAR(80),
    branch_code     VARCHAR(10),
    account_number  TEXT,                        -- encrypted
    commission_pct  NUMERIC(6,3) NOT NULL DEFAULT 0 CHECK (commission_pct BETWEEN 0 AND 100),
    commission_vat  BOOLEAN NOT NULL DEFAULT FALSE,   -- the agency adds VAT to its commission
    reserve_per_month NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (reserve_per_month >= 0),
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_prop_owners_tenant ON property_owners (tenant_id, active);

ALTER TABLE properties ADD COLUMN IF NOT EXISTS owner_id UUID;
CREATE INDEX IF NOT EXISTS idx_properties_owner ON properties (owner_id);

CREATE TABLE IF NOT EXISTS property_owner_expenses (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    owner_id     UUID NOT NULL REFERENCES property_owners(id),
    property_id  UUID,
    expense_date DATE NOT NULL,
    description  VARCHAR(200) NOT NULL,
    supplier     VARCHAR(150),
    invoice_ref  VARCHAR(60),
    amount_excl  NUMERIC(14,2) NOT NULL CHECK (amount_excl > 0),
    vat          NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (vat >= 0),
    statement_id UUID,
    created_by   UUID,
    created_at   TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_prop_owner_exp_open ON property_owner_expenses (tenant_id, owner_id) WHERE statement_id IS NULL;

CREATE TABLE IF NOT EXISTS property_owner_statements (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    owner_id         UUID NOT NULL REFERENCES property_owners(id),
    period_year      INT NOT NULL,
    period_month     INT NOT NULL CHECK (period_month BETWEEN 1 AND 12),
    number           VARCHAR(30),
    collected        NUMERIC(14,2) NOT NULL,
    commission_excl  NUMERIC(14,2) NOT NULL,
    commission_vat   NUMERIC(14,2) NOT NULL,
    expenses         NUMERIC(14,2) NOT NULL,
    brought_forward  NUMERIC(14,2) NOT NULL DEFAULT 0,
    reserve_held     NUMERIC(14,2) NOT NULL,
    payout           NUMERIC(14,2) NOT NULL,
    carried_forward  NUMERIC(14,2) NOT NULL DEFAULT 0,
    detail           TEXT NOT NULL,                      -- the unit and deduction lines as shown on the PDF, frozen at issue
    status           VARCHAR(8) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ISSUED','PAID')),
    issued_at        TIMESTAMP,
    issued_by        UUID,
    paid_on          DATE,
    paid_reference   VARCHAR(100),
    created_at       TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_prop_owner_stmt_live ON property_owner_statements (owner_id, period_year, period_month);
CREATE INDEX IF NOT EXISTS idx_prop_owner_stmt_tenant ON property_owner_statements (tenant_id, status);
