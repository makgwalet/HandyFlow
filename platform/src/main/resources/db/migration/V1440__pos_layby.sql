-- POS-9b: layby. Off until a POS administrator turns it on. Goods are taken out of stock when the layby starts; the sale (and its VAT and revenue)
-- is recorded when the customer collects. Deposits are not in the ledger until then.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS layby_enabled         BOOLEAN       NOT NULL DEFAULT FALSE;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS layby_cancel_fee_pct  NUMERIC(5,2)  NOT NULL DEFAULT 10;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS layby_cancel_fee_min  NUMERIC(15,2) NOT NULL DEFAULT 50;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS layby_max_months      INTEGER       NOT NULL DEFAULT 6;
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS layby_min_deposit_pct NUMERIC(5,2)  NOT NULL DEFAULT 10;

CREATE SEQUENCE IF NOT EXISTS pos_layby_seq;

CREATE TABLE IF NOT EXISTS pos_laybys (
    id                  UUID          PRIMARY KEY,
    tenant_id           UUID          NOT NULL,
    layby_number        VARCHAR(20)   NOT NULL,
    customer_id         UUID          NOT NULL,
    customer_name       VARCHAR(255),
    status              VARCHAR(12)   NOT NULL DEFAULT 'ACTIVE',
    total_amount        NUMERIC(15,2) NOT NULL,
    paid_amount         NUMERIC(15,2) NOT NULL DEFAULT 0,
    due_date            DATE          NOT NULL,
    notes               VARCHAR(500),
    created_by          UUID,
    created_by_name     VARCHAR(255),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    completed_at        TIMESTAMPTZ,
    sale_transaction_id UUID,
    cancelled_at        TIMESTAMPTZ,
    cancel_reason       VARCHAR(200),
    cancel_fee          NUMERIC(15,2),
    refund_amount       NUMERIC(15,2),
    CONSTRAINT ck_pos_laybys_status CHECK (status IN ('ACTIVE','COMPLETED','CANCELLED')),
    CONSTRAINT ck_pos_laybys_amounts CHECK (total_amount > 0 AND paid_amount >= 0 AND paid_amount <= total_amount),
    CONSTRAINT uq_pos_laybys_number UNIQUE (tenant_id, layby_number)
);
CREATE INDEX IF NOT EXISTS ix_pos_laybys_tenant_status ON pos_laybys (tenant_id, status, due_date);
CREATE INDEX IF NOT EXISTS ix_pos_laybys_customer ON pos_laybys (tenant_id, customer_id);

CREATE TABLE IF NOT EXISTS pos_layby_items (
    id                UUID          PRIMARY KEY,
    tenant_id         UUID          NOT NULL,
    layby_id          UUID          NOT NULL REFERENCES pos_laybys (id),
    catalogue_item_id UUID          NOT NULL,
    item_name         VARCHAR(255)  NOT NULL,
    qty               NUMERIC(15,3) NOT NULL,
    unit_price        NUMERIC(15,4) NOT NULL,
    line_total        NUMERIC(15,2) NOT NULL,
    CONSTRAINT ck_pos_layby_items_qty CHECK (qty > 0)
);
CREATE INDEX IF NOT EXISTS ix_pos_layby_items_layby ON pos_layby_items (layby_id);

CREATE TABLE IF NOT EXISTS pos_layby_payments (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    layby_id        UUID          NOT NULL REFERENCES pos_laybys (id),
    kind            VARCHAR(8)    NOT NULL,
    method          VARCHAR(8)    NOT NULL,
    amount          NUMERIC(15,2) NOT NULL,
    reference       VARCHAR(100),
    cash_session_id UUID,
    created_by      UUID,
    created_by_name VARCHAR(255),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_layby_payments_kind   CHECK (kind IN ('PAYMENT','REFUND')),
    CONSTRAINT ck_pos_layby_payments_method CHECK (method IN ('CASH','CARD','EFT')),
    CONSTRAINT ck_pos_layby_payments_amount CHECK (amount > 0)
);
CREATE INDEX IF NOT EXISTS ix_pos_layby_payments_layby ON pos_layby_payments (layby_id, created_at);
