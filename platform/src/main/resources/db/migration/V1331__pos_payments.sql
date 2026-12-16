-- POS phase 1B-3a. Re-runnable. Adds the payment record table and the record_payments setting.
-- Nothing reads or writes the table yet (1B-3b does, only for tenants that turn the setting on).
CREATE TABLE IF NOT EXISTS pos_payments (
    id                  UUID         PRIMARY KEY,
    tenant_id           UUID         NOT NULL,
    transaction_id      UUID         NOT NULL,
    direction           VARCHAR(8)   NOT NULL,
    method              VARCHAR(10)  NOT NULL,
    amount              NUMERIC(15,2) NOT NULL,
    amount_tendered     NUMERIC(15,2),
    provider            VARCHAR(20)  NOT NULL DEFAULT 'MANUAL',
    provider_ref        VARCHAR(100),
    status              VARCHAR(10)  NOT NULL DEFAULT 'CONFIRMED',
    original_payment_id UUID,
    session_id          UUID,
    till_id             UUID,
    created_by          UUID,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_payments_direction CHECK (direction IN ('SALE', 'REFUND')),
    CONSTRAINT ck_pos_payments_method    CHECK (method IN ('CASH', 'CARD', 'EFT', 'ACCOUNT', 'VOUCHER')),
    CONSTRAINT ck_pos_payments_status    CHECK (status IN ('CONFIRMED', 'FAILED', 'REVERSED')),
    CONSTRAINT ck_pos_payments_amount    CHECK (amount > 0),
    CONSTRAINT ck_pos_payments_refund_link CHECK (direction <> 'REFUND' OR original_payment_id IS NOT NULL OR provider = 'MANUAL')
);
CREATE INDEX IF NOT EXISTS ix_pos_payments_txn     ON pos_payments (tenant_id, transaction_id);
CREATE INDEX IF NOT EXISTS ix_pos_payments_session ON pos_payments (tenant_id, session_id) WHERE session_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_pos_payments_original ON pos_payments (original_payment_id) WHERE original_payment_id IS NOT NULL;
-- A provider's own reference is unique per tenant and provider. A typed (MANUAL) reference can repeat by mistake, so it is not.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_payments_provider_ref
    ON pos_payments (tenant_id, provider, provider_ref) WHERE provider <> 'MANUAL' AND provider_ref IS NOT NULL;

ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS record_payments BOOLEAN NOT NULL DEFAULT FALSE;
