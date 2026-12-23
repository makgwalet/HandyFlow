-- Warehousing: what is on a pallet licence plate. A plate may list stock lines (whse_inventory rows, all at one location) with a quantity each.
-- This is a RECORD only: stock quantities, putaway, transfers and picking are unchanged. The quantities on plates for one stock line may never
-- add up to more than is on hand when they are set. New table only. Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_plate_lines (
    id           UUID PRIMARY KEY,
    tenant_id    UUID          NOT NULL,
    plate_id     UUID          NOT NULL REFERENCES whse_license_plates (id),
    inventory_id UUID          NOT NULL REFERENCES whse_inventory (id),
    qty          NUMERIC(12,3) NOT NULL,
    added_by     UUID,
    added_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_plate_line UNIQUE (plate_id, inventory_id),
    CONSTRAINT chk_whse_plate_line_qty CHECK (qty > 0)
);
CREATE INDEX IF NOT EXISTS idx_whse_plate_lines_inventory ON whse_plate_lines (tenant_id, inventory_id);
CREATE INDEX IF NOT EXISTS idx_whse_plate_lines_plate ON whse_plate_lines (tenant_id, plate_id);
