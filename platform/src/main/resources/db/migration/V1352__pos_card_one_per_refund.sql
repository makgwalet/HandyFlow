-- G5: one store credit card per refund, and one gift card per card sale, enforced by the database. Re-runnable.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_cards_source_refund ON pos_cards (tenant_id, source_refund_id) WHERE source_refund_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_cards_source_sale   ON pos_cards (tenant_id, source_sale_id)   WHERE source_sale_id   IS NOT NULL;
