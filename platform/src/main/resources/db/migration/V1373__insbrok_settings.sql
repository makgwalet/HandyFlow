-- Insurance Brokerage: per-company settings. VAT on commission defaults to 0 so nothing changes until an admin sets it
-- (the treatment itself is for the brokerage's own tax adviser to confirm).
CREATE TABLE IF NOT EXISTS insbrok_settings (
    tenant_id    UUID PRIMARY KEY,
    vat_rate_pct NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (vat_rate_pct >= 0 AND vat_rate_pct <= 100),
    updated_by   UUID,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
