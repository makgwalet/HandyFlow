-- A quote can be invoiced in parts (a deposit now, the balance later). One row per invoice made from part of a quote.
CREATE TABLE IF NOT EXISTS inv_quote_billing (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    quote_id   UUID NOT NULL,
    invoice_id UUID NOT NULL UNIQUE,
    percent    NUMERIC(5,2) NOT NULL CHECK (percent > 0 AND percent <= 100),
    is_final   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_inv_quote_billing_quote ON inv_quote_billing (tenant_id, quote_id);
