-- Warehousing: transfer orders between two warehouses of the same company, with the stock "in transit" in between.
--
-- A transfer order is DRAFT until it is dispatched. Dispatching takes the stock out of the source locations (one TRANSFER ledger row out per line,
-- unallocated AVAILABLE stock only); from then on it is IN_TRANSIT and counted in neither warehouse. Each line is then received at a location of the
-- destination warehouse (TRANSFER row in), partly or in full, or the missing remainder is put back at a source-warehouse location (TRANSFER row in).
-- When every line is fully received or returned the order is RECEIVED. Nothing is written off here; a loss is an ordinary approved adjustment.
-- Only a DRAFT can be cancelled. The stock ledger stays append-only: nothing is edited, every step is a new row.
-- New tables only; nothing existing changes. Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_transfer_orders (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID         NOT NULL,
    number             VARCHAR(20)  NOT NULL,
    client_id          UUID         NOT NULL REFERENCES whse_clients (id),
    from_warehouse_id  UUID         NOT NULL,
    to_warehouse_id    UUID         NOT NULL,
    status             VARCHAR(12)  NOT NULL DEFAULT 'DRAFT',
    notes              TEXT,
    created_by         UUID,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    dispatched_by      UUID,
    dispatched_at      TIMESTAMPTZ,
    completed_at       TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    CONSTRAINT uq_whse_transfer_number UNIQUE (tenant_id, number),
    CONSTRAINT chk_whse_transfer_status CHECK (status IN ('DRAFT', 'IN_TRANSIT', 'RECEIVED', 'CANCELLED')),
    CONSTRAINT chk_whse_transfer_different CHECK (from_warehouse_id <> to_warehouse_id),
    CONSTRAINT fk_whse_transfer_from FOREIGN KEY (tenant_id, from_warehouse_id) REFERENCES whse_warehouses (tenant_id, id),
    CONSTRAINT fk_whse_transfer_to FOREIGN KEY (tenant_id, to_warehouse_id) REFERENCES whse_warehouses (tenant_id, id)
);
CREATE INDEX IF NOT EXISTS idx_whse_transfer_status ON whse_transfer_orders (tenant_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS whse_transfer_lines (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID          NOT NULL,
    transfer_id        UUID          NOT NULL REFERENCES whse_transfer_orders (id),
    item_id            UUID          NOT NULL REFERENCES whse_items (id),
    lot_id             UUID          REFERENCES whse_lots (id),
    from_location_id   UUID          NOT NULL REFERENCES whse_locations (id),
    qty_planned        NUMERIC(12,3) NOT NULL,
    qty_sent           NUMERIC(12,3) NOT NULL DEFAULT 0,
    qty_received       NUMERIC(12,3) NOT NULL DEFAULT 0,
    qty_returned       NUMERIC(12,3) NOT NULL DEFAULT 0,
    CONSTRAINT chk_whse_transfer_line_planned CHECK (qty_planned > 0),
    CONSTRAINT chk_whse_transfer_line_sent CHECK (qty_sent >= 0 AND qty_sent <= qty_planned),
    CONSTRAINT chk_whse_transfer_line_arrived CHECK (qty_received >= 0 AND qty_returned >= 0 AND qty_received + qty_returned <= qty_sent)
);
CREATE INDEX IF NOT EXISTS idx_whse_transfer_lines_order ON whse_transfer_lines (tenant_id, transfer_id);
