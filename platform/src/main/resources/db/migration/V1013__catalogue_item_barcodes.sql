-- Extra barcodes for an item (case, inner pack, supplier). The item's own barcode stays on catalogue_items.
CREATE TABLE IF NOT EXISTS catalogue_item_barcodes (
    id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    item_id     UUID         NOT NULL REFERENCES catalogue_items(id) ON DELETE CASCADE,
    barcode     VARCHAR(40)  NOT NULL,
    note        VARCHAR(60),
    created_at  TIMESTAMP    NOT NULL DEFAULT now(),
    created_by  UUID,
    CONSTRAINT pk_catalogue_item_barcodes PRIMARY KEY (id)
);
-- Not unique on purpose: a deleted item keeps its extras (so a restore brings them back) and must not block the code. The service checks live items.
CREATE INDEX IF NOT EXISTS ix_catalogue_item_barcodes_code ON catalogue_item_barcodes (tenant_id, LOWER(barcode));
CREATE INDEX IF NOT EXISTS ix_catalogue_item_barcodes_item ON catalogue_item_barcodes (item_id);
