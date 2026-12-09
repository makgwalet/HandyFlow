-- Collections Agency: approved reversal of a debtor receipt held in trust.
-- A reversal is a new append-only ledger row that points at the receipt it cancels; the receipt itself is never edited.
ALTER TABLE collagency_trust_transactions ADD COLUMN IF NOT EXISTS reverses_transaction_id UUID;

ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_type;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_type
    CHECK (transaction_type IN ('RECEIPT', 'REMITTANCE', 'REVERSAL'));

ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_receipt_has_debtor;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_receipt_has_debtor
    CHECK (
        (transaction_type IN ('RECEIPT', 'REVERSAL') AND debtor_account_id IS NOT NULL)
        OR (transaction_type = 'REMITTANCE' AND debtor_account_id IS NULL)
    );

ALTER TABLE collagency_trust_transactions DROP CONSTRAINT IF EXISTS chk_collagency_trust_reversal_target;
ALTER TABLE collagency_trust_transactions ADD CONSTRAINT chk_collagency_trust_reversal_target
    CHECK ((transaction_type = 'REVERSAL') = (reverses_transaction_id IS NOT NULL));

-- A receipt can be reversed once only.
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_trust_one_reversal
    ON collagency_trust_transactions (tenant_id, reverses_transaction_id)
    WHERE reverses_transaction_id IS NOT NULL;
