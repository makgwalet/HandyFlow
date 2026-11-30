-- Pack sizes of an item: "Box of 12" means 12 of the item's own unit. Used to buy by the box and sell by the each.
CREATE TABLE IF NOT EXISTS catalogue_item_packs (
    id          UUID           NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID           NOT NULL,
    item_id     UUID           NOT NULL REFERENCES catalogue_items(id) ON DELETE CASCADE,
    name        VARCHAR(40)    NOT NULL,
    quantity    NUMERIC(14,3)  NOT NULL,
    price       NUMERIC(14,2),
    created_at  TIMESTAMP      NOT NULL DEFAULT now(),
    created_by  UUID,
    CONSTRAINT pk_catalogue_item_packs PRIMARY KEY (id),
    CONSTRAINT ck_catalogue_item_packs_qty CHECK (quantity > 0),
    CONSTRAINT ck_catalogue_item_packs_price CHECK (price IS NULL OR price >= 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_catalogue_item_packs_name ON catalogue_item_packs (item_id, LOWER(name));
