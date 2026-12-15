-- Booking Agency: credit on a client's account.
-- A credit note may now be made on an invoice the client has already paid. What was paid beyond the invoice's worth is credit on the
-- account (the ledger already holds it: the credit note reversed the revenue against debtors). It can then be used against a later
-- invoice; that only moves the credit between invoices and posts nothing to the ledger.

-- credit_moved: credit that has been moved onto (+) or off (-) this invoice from another invoice of the same client.
ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS credit_moved numeric(15,2) NOT NULL DEFAULT 0;

-- Credit notes can no longer be limited by what is owed; they are limited by the invoice total.
ALTER TABLE booka_invoices DROP CONSTRAINT IF EXISTS ck_booka_invoice_credited;
ALTER TABLE booka_invoices ADD CONSTRAINT ck_booka_invoice_credited CHECK (credited_amount >= 0 AND credited_amount <= total) NOT VALID;

-- Credit moved onto an invoice can never be more than the invoice is worth once paid and credited are counted.
ALTER TABLE booka_invoices DROP CONSTRAINT IF EXISTS ck_booka_invoice_moved;
ALTER TABLE booka_invoices ADD CONSTRAINT ck_booka_invoice_moved CHECK (credit_moved <= total) NOT VALID;

CREATE TABLE IF NOT EXISTS booka_credit_moves (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL,
    client_id       uuid NOT NULL,
    from_invoice_id uuid NOT NULL REFERENCES booka_invoices (id),
    to_invoice_id   uuid NOT NULL REFERENCES booka_invoices (id),
    amount          numeric(15,2) NOT NULL CHECK (amount > 0),
    moved_by        uuid,
    moved_by_name   varchar(200),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_booka_credit_move_different CHECK (from_invoice_id <> to_invoice_id)
);
CREATE INDEX IF NOT EXISTS idx_booka_credit_moves_client ON booka_credit_moves (client_id);
CREATE INDEX IF NOT EXISTS idx_booka_credit_moves_to ON booka_credit_moves (to_invoice_id);
