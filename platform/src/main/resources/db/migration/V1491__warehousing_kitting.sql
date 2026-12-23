-- Warehousing: kitting. A kit is an ordinary client item with a recipe (a list of component items and how many go into one kit).
-- Building kits takes good, unallocated component stock out of locations (one KIT_USE ledger row per pick) and puts the finished kits into a location
-- (one KIT_BUILD row), all in one warehouse. A build is a record that is never edited: the components it actually used are kept on it, so changing the
-- recipe later changes nothing in the past. Not billed. Safe to run twice.

ALTER TABLE whse_stock_movements DROP CONSTRAINT IF EXISTS chk_whse_movement_type;
ALTER TABLE whse_stock_movements ADD CONSTRAINT chk_whse_movement_type CHECK (movement_type IN (
    'RECEIPT', 'PICK', 'ADJUSTMENT',
    'PUTAWAY', 'TRANSFER', 'SHIP', 'RETURN', 'DAMAGE', 'LOSS', 'FOUND', 'QUARANTINE', 'RELEASE', 'COUNT_VARIANCE',
    'KIT_USE', 'KIT_BUILD'));

CREATE TABLE IF NOT EXISTS whse_kit_recipes (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL,
    client_id   UUID        NOT NULL REFERENCES whse_clients (id),
    kit_item_id UUID        NOT NULL REFERENCES whse_items (id),
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_kit_recipe UNIQUE (tenant_id, client_id, kit_item_id)
);

CREATE TABLE IF NOT EXISTS whse_kit_recipe_lines (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL,
    recipe_id         UUID          NOT NULL REFERENCES whse_kit_recipes (id),
    component_item_id UUID          NOT NULL REFERENCES whse_items (id),
    qty_per_kit       NUMERIC(12,3) NOT NULL CHECK (qty_per_kit > 0),
    CONSTRAINT uq_whse_kit_recipe_line UNIQUE (recipe_id, component_item_id)
);

CREATE TABLE IF NOT EXISTS whse_kit_builds (
    id              UUID PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    number          VARCHAR(20)   NOT NULL,
    recipe_id       UUID          NOT NULL REFERENCES whse_kit_recipes (id),
    client_id       UUID          NOT NULL REFERENCES whse_clients (id),
    kit_item_id     UUID          NOT NULL REFERENCES whse_items (id),
    qty_kits        NUMERIC(12,3) NOT NULL CHECK (qty_kits > 0),
    kit_location_id UUID          NOT NULL REFERENCES whse_locations (id),
    notes           TEXT,
    built_by        UUID,
    built_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_kit_build_number UNIQUE (tenant_id, number)
);
CREATE INDEX IF NOT EXISTS idx_whse_kit_builds_time ON whse_kit_builds (tenant_id, built_at DESC);

CREATE TABLE IF NOT EXISTS whse_kit_build_lines (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL,
    build_id          UUID          NOT NULL REFERENCES whse_kit_builds (id),
    component_item_id UUID          NOT NULL REFERENCES whse_items (id),
    lot_id            UUID          REFERENCES whse_lots (id),
    location_id       UUID          NOT NULL REFERENCES whse_locations (id),
    qty_used          NUMERIC(12,3) NOT NULL CHECK (qty_used > 0)
);
CREATE INDEX IF NOT EXISTS idx_whse_kit_build_lines ON whse_kit_build_lines (tenant_id, build_id);

-- A finished build is a record: it is never changed or removed.
CREATE OR REPLACE FUNCTION whse_kit_build_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A kit build is a record and cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_whse_kit_builds_immutable ON whse_kit_builds;
CREATE TRIGGER trg_whse_kit_builds_immutable BEFORE UPDATE OR DELETE ON whse_kit_builds FOR EACH ROW EXECUTE FUNCTION whse_kit_build_immutable();
DROP TRIGGER IF EXISTS trg_whse_kit_build_lines_immutable ON whse_kit_build_lines;
CREATE TRIGGER trg_whse_kit_build_lines_immutable BEFORE UPDATE OR DELETE ON whse_kit_build_lines FOR EACH ROW EXECUTE FUNCTION whse_kit_build_immutable();
