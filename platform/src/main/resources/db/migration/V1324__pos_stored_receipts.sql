-- POS phase 1B: stored receipt and reprint count. Re-runnable. Off by default (pos_settings.store_receipts).
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS store_receipts BOOLEAN NOT NULL DEFAULT FALSE;

-- One stored receipt per transaction (a refund is its own transaction row, so it has its own).
-- The snapshot is what was printed first; later requests return it unchanged and bump print_count.
CREATE TABLE IF NOT EXISTS pos_receipts (
    id              UUID PRIMARY KEY,
    tenant_id       UUID        NOT NULL,
    transaction_id  UUID        NOT NULL,
    snapshot        TEXT        NOT NULL,
    print_count     INT         NOT NULL DEFAULT 1,
    issued_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    issued_by       UUID,
    last_printed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_printed_by UUID
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_receipts_txn ON pos_receipts (tenant_id, transaction_id);
