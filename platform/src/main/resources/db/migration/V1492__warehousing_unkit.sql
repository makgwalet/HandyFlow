-- Warehousing: un-kitting. A finished kit build can be taken apart again, in part or in full, as a new record: the kits leave a location (KIT_UNBUILD ledger row)
-- and each component comes back in its own lot to a location the user chooses (KIT_RETURN rows), in the same proportion that build used it.
-- The build itself is never changed; an un-kit points at it. Not billed. Safe to run twice.

ALTER TABLE whse_stock_movements DROP CONSTRAINT IF EXISTS chk_whse_movement_type;
ALTER TABLE whse_stock_movements ADD CONSTRAINT chk_whse_movement_type CHECK (movement_type IN (
    'RECEIPT', 'PICK', 'ADJUSTMENT',
    'PUTAWAY', 'TRANSFER', 'SHIP', 'RETURN', 'DAMAGE', 'LOSS', 'FOUND', 'QUARANTINE', 'RELEASE', 'COUNT_VARIANCE',
    'KIT_USE', 'KIT_BUILD', 'KIT_UNBUILD', 'KIT_RETURN'));

CREATE TABLE IF NOT EXISTS whse_kit_unbuilds (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    number           VARCHAR(20)   NOT NULL,
    build_id         UUID          NOT NULL REFERENCES whse_kit_builds (id),
    qty_kits         NUMERIC(12,3) NOT NULL CHECK (qty_kits > 0),
    from_location_id UUID          NOT NULL REFERENCES whse_locations (id),
    notes            TEXT,
    done_by          UUID,
    done_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_kit_unbuild_number UNIQUE (tenant_id, number)
);
CREATE INDEX IF NOT EXISTS idx_whse_kit_unbuilds_build ON whse_kit_unbuilds (tenant_id, build_id);

CREATE TABLE IF NOT EXISTS whse_kit_unbuild_lines (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL,
    unbuild_id        UUID          NOT NULL REFERENCES whse_kit_unbuilds (id),
    component_item_id UUID          NOT NULL REFERENCES whse_items (id),
    lot_id            UUID          REFERENCES whse_lots (id),
    location_id       UUID          NOT NULL REFERENCES whse_locations (id),
    qty_returned      NUMERIC(12,3) NOT NULL CHECK (qty_returned > 0)
);
CREATE INDEX IF NOT EXISTS idx_whse_kit_unbuild_lines ON whse_kit_unbuild_lines (tenant_id, unbuild_id);

-- Records, like builds: never changed or removed (the function is the one from V1491).
DROP TRIGGER IF EXISTS trg_whse_kit_unbuilds_immutable ON whse_kit_unbuilds;
CREATE TRIGGER trg_whse_kit_unbuilds_immutable BEFORE UPDATE OR DELETE ON whse_kit_unbuilds FOR EACH ROW EXECUTE FUNCTION whse_kit_build_immutable();
DROP TRIGGER IF EXISTS trg_whse_kit_unbuild_lines_immutable ON whse_kit_unbuild_lines;
CREATE TRIGGER trg_whse_kit_unbuild_lines_immutable BEFORE UPDATE OR DELETE ON whse_kit_unbuild_lines FOR EACH ROW EXECUTE FUNCTION whse_kit_build_immutable();
