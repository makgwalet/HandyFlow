-- O1: a durable key the till puts on a sale, so a late or repeated send of the same sale can never make a second one.
-- Behaviour-preserving: the column is empty for every existing sale and for any sale sent without a key.
ALTER TABLE pos_transactions
    ADD COLUMN IF NOT EXISTS client_transaction_id VARCHAR(64)
        CHECK (client_transaction_id IS NULL OR length(btrim(client_transaction_id)) > 0);

CREATE UNIQUE INDEX IF NOT EXISTS ux_pos_transactions_client_txn
    ON pos_transactions (tenant_id, client_transaction_id)
    WHERE client_transaction_id IS NOT NULL;
