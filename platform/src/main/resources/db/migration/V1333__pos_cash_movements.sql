-- POS phase 2B. Re-runnable. Cash drops (to the safe), paid-outs and paid-ins inside a cash session. Insert-only.
-- Recorded in POS only: nothing here posts to the ledger. The setting is off by default.
CREATE TABLE IF NOT EXISTS pos_cash_movements (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    session_id      UUID          NOT NULL,
    till_id         UUID,
    movement_type   VARCHAR(10)   NOT NULL,
    amount          NUMERIC(15,2) NOT NULL,
    reason          VARCHAR(200),
    client_key      VARCHAR(64),
    created_by      UUID,
    created_by_name VARCHAR(255),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_cash_movements_type   CHECK (movement_type IN ('DROP', 'PAID_OUT', 'PAID_IN')),
    CONSTRAINT ck_pos_cash_movements_amount CHECK (amount > 0),
    CONSTRAINT ck_pos_cash_movements_paidout_reason CHECK (movement_type <> 'PAID_OUT' OR (reason IS NOT NULL AND btrim(reason) <> ''))
);
CREATE INDEX IF NOT EXISTS ix_pos_cash_movements_session ON pos_cash_movements (tenant_id, session_id, created_at);
-- A double tap with the same client key records once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_cash_movements_key ON pos_cash_movements (tenant_id, session_id, client_key) WHERE client_key IS NOT NULL;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS cash_movements BOOLEAN NOT NULL DEFAULT FALSE;
