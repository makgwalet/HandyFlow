-- Booking Agency credit notes: reduce what an invoice still owes, with their own number series and ledger posting.
ALTER TABLE booka_invoices ADD COLUMN IF NOT EXISTS credited_amount numeric(15,2) NOT NULL DEFAULT 0;

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_booka_invoice_credited') THEN
        ALTER TABLE booka_invoices ADD CONSTRAINT ck_booka_invoice_credited
            CHECK (credited_amount >= 0 AND amount_paid + credited_amount <= total) NOT VALID;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS booka_credit_notes (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL,
    invoice_id    uuid NOT NULL REFERENCES booka_invoices (id),
    client_id     uuid NOT NULL,
    credit_number varchar(30) NOT NULL,
    issue_date    date NOT NULL,
    reason        varchar(500) NOT NULL,
    subtotal      numeric(15,2) NOT NULL CHECK (subtotal >= 0),
    vat_amount    numeric(15,2) NOT NULL CHECK (vat_amount >= 0),
    total         numeric(15,2) NOT NULL CHECK (total > 0),
    created_by    uuid,
    created_by_name varchar(200),
    created_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_booka_credit_number UNIQUE (tenant_id, credit_number),
    CONSTRAINT ck_booka_credit_total CHECK (subtotal + vat_amount = total)
);
CREATE INDEX IF NOT EXISTS idx_booka_credit_notes_invoice ON booka_credit_notes (invoice_id);
CREATE INDEX IF NOT EXISTS idx_booka_credit_notes_client ON booka_credit_notes (client_id);
