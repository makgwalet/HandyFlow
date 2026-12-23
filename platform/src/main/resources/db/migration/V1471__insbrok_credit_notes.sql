-- Insurance Brokerage: credit notes against commission invoices. A credit note lowers what is still owed on one invoice and posts the reverse of the
-- invoice's own entry (revenue, VAT and receivable). It can never be edited or deleted: a mistake is put right by the next step, not by changing it.
-- No tax rate is stored or assumed: the VAT part is worked out from the invoice's own recorded amounts. Holds no client identity numbers.

ALTER TABLE insbrok_commission_invoices ADD COLUMN IF NOT EXISTS credited_amount NUMERIC(15,2) NOT NULL DEFAULT 0 CHECK (credited_amount >= 0);

CREATE TABLE IF NOT EXISTS insbrok_commission_credit_notes (
    id                 UUID           PRIMARY KEY,
    tenant_id          UUID           NOT NULL,
    invoice_id         UUID           NOT NULL REFERENCES insbrok_commission_invoices (id),
    credit_note_number VARCHAR(30)    NOT NULL,
    subtotal           NUMERIC(15,2)  NOT NULL CHECK (subtotal >= 0),
    vat_amount         NUMERIC(15,2)  NOT NULL CHECK (vat_amount >= 0),
    total              NUMERIC(15,2)  NOT NULL CHECK (total > 0 AND total = subtotal + vat_amount),
    reason             TEXT           NOT NULL CHECK (length(btrim(reason)) >= 5),
    issued_on          DATE           NOT NULL,
    issued_by          UUID,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, credit_note_number)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_credit_notes_invoice ON insbrok_commission_credit_notes (tenant_id, invoice_id);

CREATE OR REPLACE FUNCTION insbrok_credit_notes_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A credit note cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_insbrok_credit_notes_locked ON insbrok_commission_credit_notes;
CREATE TRIGGER trg_insbrok_credit_notes_locked BEFORE UPDATE OR DELETE ON insbrok_commission_credit_notes
    FOR EACH ROW EXECUTE FUNCTION insbrok_credit_notes_locked();
