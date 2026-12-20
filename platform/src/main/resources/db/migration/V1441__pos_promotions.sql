-- POS-9c: promotions v1 (percent off, optional "buy N or more", date range, all items or chosen items).
CREATE TABLE IF NOT EXISTS pos_promotions (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    name            VARCHAR(100)  NOT NULL,
    discount_pct    NUMERIC(5,2)  NOT NULL,
    min_qty         NUMERIC(15,3) NOT NULL DEFAULT 1,
    all_items       BOOLEAN       NOT NULL DEFAULT FALSE,
    starts_on       DATE          NOT NULL,
    ends_on         DATE,
    active          BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by      UUID,
    created_by_name VARCHAR(255),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_promotions_pct   CHECK (discount_pct > 0 AND discount_pct <= 90),
    CONSTRAINT ck_pos_promotions_qty   CHECK (min_qty > 0),
    CONSTRAINT ck_pos_promotions_dates CHECK (ends_on IS NULL OR ends_on >= starts_on)
);
CREATE INDEX IF NOT EXISTS ix_pos_promotions_tenant ON pos_promotions (tenant_id, active, starts_on);

CREATE TABLE IF NOT EXISTS pos_promotion_items (
    promotion_id      UUID NOT NULL REFERENCES pos_promotions (id) ON DELETE CASCADE,
    tenant_id         UUID NOT NULL,
    catalogue_item_id UUID NOT NULL,
    item_name         VARCHAR(255),
    PRIMARY KEY (promotion_id, catalogue_item_id)
);

-- Layby (POS-9b): the discount a layby line was priced with, so collecting it never re-prices it.
ALTER TABLE pos_layby_items ADD COLUMN IF NOT EXISTS discount_pct NUMERIC(5,2) NOT NULL DEFAULT 0;
