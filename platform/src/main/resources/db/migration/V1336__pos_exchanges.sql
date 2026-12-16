-- Phase 2D exchanges. A sale and the refund it exchanges for carry the same exchange_id. Old rows stay empty.
ALTER TABLE pos_transactions ADD COLUMN IF NOT EXISTS exchange_id UUID;
CREATE INDEX IF NOT EXISTS ix_pos_transactions_exchange ON pos_transactions (tenant_id, exchange_id) WHERE exchange_id IS NOT NULL;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS exchanges BOOLEAN NOT NULL DEFAULT FALSE;
