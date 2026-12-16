-- POS stock moves into Supply Chain: one opening balance per item per location, however often the copy is run. Re-runnable.
CREATE UNIQUE INDEX IF NOT EXISTS uq_sc_movements_pos_migration
    ON sc_stock_movements (tenant_id, reference_type, reference_id, inventory_id, movement_type)
    WHERE reference_type = 'POS_MIGRATION';
