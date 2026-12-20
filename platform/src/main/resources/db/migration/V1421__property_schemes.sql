-- Community schemes (body corporate / HOA): members with participation quotas, yearly budget, monthly levies, special levies, receipts (PR-32).
CREATE TABLE IF NOT EXISTS property_schemes (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    property_id UUID         NOT NULL UNIQUE,
    name        VARCHAR(150) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS property_scheme_members (
    id         UUID PRIMARY KEY,
    tenant_id  UUID          NOT NULL,
    scheme_id  UUID          NOT NULL REFERENCES property_schemes(id),
    unit_id    UUID          NOT NULL,
    name       VARCHAR(150)  NOT NULL,
    email      VARCHAR(200),
    phone      VARCHAR(30),
    quota      NUMERIC(9,4)  NOT NULL CHECK (quota > 0 AND quota <= 100),   -- participation quota, in percent
    active     BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (scheme_id, unit_id)
);

CREATE TABLE IF NOT EXISTS property_scheme_budgets (
    id        UUID PRIMARY KEY,
    tenant_id UUID          NOT NULL,
    scheme_id UUID          NOT NULL REFERENCES property_schemes(id),
    year      INT           NOT NULL CHECK (year BETWEEN 2000 AND 2100),
    line      VARCHAR(80)   NOT NULL,
    kind      VARCHAR(10)   NOT NULL DEFAULT 'OPERATING' CHECK (kind IN ('OPERATING', 'RESERVE')),
    amount    NUMERIC(14,2) NOT NULL CHECK (amount >= 0),
    UNIQUE (scheme_id, year, line)
);

-- A charge to a member. One monthly levy per member per month and kind; special levies are one-offs with a number.
CREATE TABLE IF NOT EXISTS property_scheme_charges (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL,
    scheme_id   UUID          NOT NULL REFERENCES property_schemes(id),
    member_id   UUID          NOT NULL REFERENCES property_scheme_members(id),
    year        INT           NOT NULL,
    month       INT           NOT NULL CHECK (month BETWEEN 1 AND 12),
    kind        VARCHAR(10)   NOT NULL CHECK (kind IN ('LEVY', 'RESERVE', 'SPECIAL')),
    seq         INT           NOT NULL DEFAULT 0,          -- 0 for monthly levies; 1, 2... for special levies in the same month
    description VARCHAR(200)  NOT NULL,
    amount      NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    created_by  UUID,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (member_id, year, month, kind, seq)
);

CREATE TABLE IF NOT EXISTS property_scheme_receipts (
    id         UUID PRIMARY KEY,
    tenant_id  UUID          NOT NULL,
    scheme_id  UUID          NOT NULL REFERENCES property_schemes(id),
    member_id  UUID          NOT NULL REFERENCES property_scheme_members(id),
    paid_on    DATE          NOT NULL,
    amount     NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    reference  VARCHAR(100),
    created_by UUID,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_scheme_receipts_member ON property_scheme_receipts (member_id, paid_on);
