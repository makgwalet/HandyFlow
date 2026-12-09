-- Collections Agency: refund of an overpayment to the debtor, out of the client's trust balance. Needs a second approver.
-- A refund is a new append-only trust ledger row of type REFUND; it needs a debtor account, like a receipt.
ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_type;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_type
    CHECK (transaction_type IN ('RECEIPT', 'REMITTANCE', 'REVERSAL', 'REFUND'));

ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_receipt_has_debtor;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_receipt_has_debtor
    CHECK (
        (transaction_type IN ('RECEIPT', 'REVERSAL', 'REFUND') AND debtor_account_id IS NOT NULL)
        OR (transaction_type = 'REMITTANCE' AND debtor_account_id IS NULL)
    );

CREATE TABLE IF NOT EXISTS collagency_refund_requests (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    client_id          UUID NOT NULL REFERENCES collagency_clients (id),
    debtor_account_id  UUID NOT NULL,
    status             VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    amount             NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    reason             TEXT NOT NULL,
    requested_by       UUID,
    requested_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by         UUID,
    decided_at         TIMESTAMPTZ,
    decision_note      TEXT,
    payment_reference  VARCHAR(100),
    transaction_id     UUID,
    CONSTRAINT chk_collagency_refund_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS idx_collagency_refund_client ON collagency_refund_requests (tenant_id, client_id, status);
-- One waiting refund per debtor account at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_refund_one_pending ON collagency_refund_requests (tenant_id, debtor_account_id) WHERE status = 'PENDING';
