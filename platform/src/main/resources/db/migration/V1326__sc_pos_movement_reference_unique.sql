-- Supply Chain stock facade for the Point of Sale. Re-runnable.
-- At most one movement of a given type per POS document per inventory row, so a replayed sale or return can never
-- take or return stock twice. Only POS references are covered; goods receipts and the rest are untouched.
CREATE UNIQUE INDEX IF NOT EXISTS uq_sc_movements_pos_reference
    ON sc_stock_movements (tenant_id, reference_type, reference_id, inventory_id, movement_type)
    WHERE reference_type IN ('POS_SALE', 'POS_REFUND', 'POS_VOID');
