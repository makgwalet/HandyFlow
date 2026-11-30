-- Payment terms agreed with one customer ("14 days", "30 days from end of month", "COD"). Overrides the company's terms
-- when an invoice for that customer is issued. Same wording rules as the company terms.
CREATE TABLE IF NOT EXISTS inv_customer_terms (
    tenant_id   UUID NOT NULL,
    customer_id UUID NOT NULL,
    terms       VARCHAR(100) NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by  UUID,
    PRIMARY KEY (tenant_id, customer_id)
);
