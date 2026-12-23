-- Warehousing: pallet licence plates. A plate is a unique number printed on a pallet label so the pallet can be scanned. This patch only issues and records
-- plates (and can void one that was printed by mistake); it does not link a plate to stock yet. Plate numbers are never reused. New table only. Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_license_plates (
    id           UUID PRIMARY KEY,
    tenant_id    UUID         NOT NULL,
    plate_number VARCHAR(20)  NOT NULL,
    warehouse_id UUID         NOT NULL,
    status       VARCHAR(10)  NOT NULL DEFAULT 'ISSUED',
    void_reason  VARCHAR(300),
    issued_by    UUID,
    issued_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    voided_by    UUID,
    voided_at    TIMESTAMPTZ,
    CONSTRAINT uq_whse_plate_number UNIQUE (tenant_id, plate_number),
    CONSTRAINT chk_whse_plate_status CHECK (status IN ('ISSUED', 'VOIDED')),
    CONSTRAINT chk_whse_plate_void CHECK (status = 'ISSUED' OR (void_reason IS NOT NULL AND length(btrim(void_reason)) >= 5 AND voided_at IS NOT NULL)),
    CONSTRAINT fk_whse_plate_warehouse FOREIGN KEY (tenant_id, warehouse_id) REFERENCES whse_warehouses (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_whse_plates_warehouse ON whse_license_plates (tenant_id, warehouse_id, issued_at DESC);
