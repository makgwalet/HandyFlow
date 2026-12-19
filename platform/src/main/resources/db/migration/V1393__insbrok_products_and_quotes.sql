-- Insurance Brokerage: an insurer product list, quote requests, the quotes insurers return, and saved comparisons.
-- Everything is typed by staff; there is no insurer integration and the system supplies no price. A saved comparison is a frozen copy of the quotes
-- as they stood when it was saved, so what a client was shown can be shown again. A quote is never edited once presented to the client.
CREATE TABLE IF NOT EXISTS insbrok_products (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    insurer_id       UUID NOT NULL,
    name             VARCHAR(100) NOT NULL,
    line_of_business VARCHAR(20) NOT NULL,
    notes            VARCHAR(500),
    active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_by       UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_products ON insbrok_products (tenant_id, insurer_id, active);

CREATE TABLE IF NOT EXISTS insbrok_quote_requests (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    client_id         UUID NOT NULL,
    line_of_business  VARCHAR(20) NOT NULL,
    description       VARCHAR(300) NOT NULL,
    status            VARCHAR(10) NOT NULL DEFAULT 'REQUESTED',
    accepted_quote_id UUID,
    policy_id         UUID,
    outcome_note      VARCHAR(500),
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_quote_requests ON insbrok_quote_requests (tenant_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_insbrok_quote_requests_client ON insbrok_quote_requests (tenant_id, client_id);

CREATE TABLE IF NOT EXISTS insbrok_quotes (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    request_id    UUID NOT NULL,
    insurer_id    UUID NOT NULL,
    product_id    UUID,
    product_name  VARCHAR(100),
    premium       NUMERIC(15,2) NOT NULL CHECK (premium > 0),
    frequency     VARCHAR(9) NOT NULL,
    excess        NUMERIC(15,2) CHECK (excess >= 0),
    sum_insured   NUMERIC(15,2) CHECK (sum_insured > 0),
    received_on   DATE NOT NULL,
    valid_until   DATE,
    limits        VARCHAR(500),
    exclusions    VARCHAR(1000),
    conditions    VARCHAR(1000),
    benefits      VARCHAR(1000),
    adviser_note  VARCHAR(500),
    created_by    UUID,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_quotes ON insbrok_quotes (tenant_id, request_id);

CREATE TABLE IF NOT EXISTS insbrok_quote_comparisons (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    request_id  UUID NOT NULL,
    version     INT NOT NULL,
    snapshot    JSONB NOT NULL,
    presented   BOOLEAN NOT NULL DEFAULT FALSE,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, request_id, version)
);
