-- ACCT-18: a credit against a fee note for a practice that does not issue tax invoices (VAT-registered practices use credit notes).
CREATE TABLE IF NOT EXISTS acc_fee_note_credits (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    client_id   UUID NOT NULL REFERENCES acc_clients (id),
    fee_note_id UUID NOT NULL REFERENCES acc_fee_notes (id),
    credit_number VARCHAR(30) NOT NULL,
    amount      NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    reason      VARCHAR(500) NOT NULL,
    credit_date DATE NOT NULL,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, credit_number)
);
CREATE INDEX IF NOT EXISTS idx_acc_fee_note_credits_note ON acc_fee_note_credits (tenant_id, fee_note_id);

CREATE TABLE IF NOT EXISTS acc_fee_note_credit_sequences (
    tenant_id UUID PRIMARY KEY,
    last_seq  INTEGER NOT NULL DEFAULT 0
);
