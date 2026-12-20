-- Agency edition: owner mandates, monthly trust reconciliation and auditor links (PR-31).
CREATE TABLE IF NOT EXISTS property_owner_mandates (
    id             UUID PRIMARY KEY,
    tenant_id      UUID          NOT NULL,
    owner_id       UUID          NOT NULL REFERENCES property_owners(id),
    property_id    UUID,                                   -- empty = all of the owner's properties
    kind           VARCHAR(12)   NOT NULL CHECK (kind IN ('FULL', 'LETTING_ONLY', 'COLLECTION')),
    start_date     DATE          NOT NULL,
    end_date       DATE,                                   -- empty = until cancelled
    notice_days    INT           NOT NULL DEFAULT 60 CHECK (notice_days BETWEEN 0 AND 365),
    commission_pct NUMERIC(6,3)  CHECK (commission_pct IS NULL OR commission_pct BETWEEN 0 AND 100),
    letting_fee    NUMERIC(14,2) CHECK (letting_fee IS NULL OR letting_fee >= 0),
    document_ref   VARCHAR(200),                           -- where the signed mandate is kept
    status         VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ENDED')),
    ended_on       DATE,
    ended_reason   VARCHAR(300),
    created_by     UUID,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX IF NOT EXISTS idx_mandates_owner ON property_owner_mandates (tenant_id, owner_id, status);

CREATE TABLE IF NOT EXISTS property_trust_recs (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    as_of            DATE          NOT NULL,
    bank_balance     NUMERIC(14,2) NOT NULL,               -- closing balance on the trust account's bank statement
    items_net        NUMERIC(14,2) NOT NULL DEFAULT 0,     -- reconciling items, net
    adjusted_bank    NUMERIC(14,2) NOT NULL,
    owners_ledger    NUMERIC(14,2) NOT NULL,               -- payouts owing + reserves + this month's rent collected
    deposits_ledger  NUMERIC(14,2) NOT NULL,               -- deposits held on active leases (as the trust summary counts them)
    ledger_total     NUMERIC(14,2) NOT NULL,
    deposit_register NUMERIC(14,2) NOT NULL,               -- deposits held per the deposit register (all leases, including ended ones not yet settled); the ledger total uses this figure
    bank_difference  NUMERIC(14,2) NOT NULL,               -- adjusted bank less ledger total
    deposit_difference NUMERIC(14,2) NOT NULL,             -- register less deposits ledger: deposits on ended leases still held. For information only
    detail           TEXT          NOT NULL,               -- per-owner lines, frozen
    note             VARCHAR(500),
    status           VARCHAR(10)   NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SIGNED_OFF')),
    prepared_by      UUID,
    signed_by        UUID,
    signed_at        TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, as_of)
);

CREATE TABLE IF NOT EXISTS property_trust_rec_items (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL,
    rec_id      UUID          NOT NULL REFERENCES property_trust_recs(id) ON DELETE CASCADE,
    kind        VARCHAR(20)   NOT NULL CHECK (kind IN ('DEPOSIT_IN_TRANSIT', 'UNPRESENTED_PAYMENT', 'OTHER_ADD', 'OTHER_LESS')),
    amount      NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    description VARCHAR(200)  NOT NULL
);

CREATE TABLE IF NOT EXISTS property_auditor_links (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    name        VARCHAR(150) NOT NULL,
    email       VARCHAR(200) NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL UNIQUE,
    from_date   DATE         NOT NULL,
    to_date     DATE         NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_by  UUID,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (to_date >= from_date)
);

CREATE TABLE IF NOT EXISTS property_auditor_views (
    id         UUID PRIMARY KEY,
    tenant_id  UUID         NOT NULL,
    link_id    UUID         NOT NULL REFERENCES property_auditor_links(id),
    ip         VARCHAR(60),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
