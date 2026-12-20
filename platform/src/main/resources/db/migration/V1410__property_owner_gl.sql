-- Owner statements post to the general ledger (PR-20). OFF until the accounts are chosen.
-- Issuing a statement moves the owner's rent out of rent income into "owners payable", takes commission and VAT to income,
-- and recovers the owner's costs. Paying the owner moves the payout from owners payable to the bank.
CREATE TABLE IF NOT EXISTS property_owner_gl (
    tenant_id        UUID PRIMARY KEY,
    enabled          BOOLEAN      NOT NULL DEFAULT FALSE,
    payable_code     VARCHAR(20),          -- liability: money held for owners
    commission_code  VARCHAR(20),          -- income: management commission
    expense_code     VARCHAR(20),          -- where costs paid for owners are recovered (clearing)
    reclass_code     VARCHAR(20),          -- income account the owners' rent was first booked to; empty = the Property rent income account
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by       UUID
);

-- What happened to each statement's journals, so a failure is visible and can be retried.
CREATE TABLE IF NOT EXISTS property_owner_gl_posts (
    id             UUID PRIMARY KEY,
    tenant_id      UUID         NOT NULL,
    statement_id   UUID         NOT NULL REFERENCES property_owner_statements(id),
    event          VARCHAR(8)   NOT NULL CHECK (event IN ('ISSUE', 'PAID')),
    posting_key    VARCHAR(200) NOT NULL,
    status         VARCHAR(10)  NOT NULL CHECK (status IN ('POSTED', 'FAILED', 'SKIPPED')),
    message        VARCHAR(400),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_owner_gl_posts_stmt ON property_owner_gl_posts (statement_id, created_at DESC);
