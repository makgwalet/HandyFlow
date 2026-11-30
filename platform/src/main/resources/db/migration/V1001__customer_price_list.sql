-- The catalogue price list a customer buys on. No row means the default (Retail) prices.
CREATE TABLE IF NOT EXISTS inv_customer_price_list (
    tenant_id     UUID NOT NULL,
    customer_id   UUID NOT NULL,
    price_list_id UUID NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by    UUID,
    PRIMARY KEY (tenant_id, customer_id)
);
