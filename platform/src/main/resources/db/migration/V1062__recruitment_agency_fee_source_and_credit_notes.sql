-- Recruitment Agency Phase 1C: where a placement's fee came from, and credit notes against invoices.

ALTER TABLE reca_placements ADD COLUMN fee_source       VARCHAR(20);
ALTER TABLE reca_placements ADD COLUMN fee_agreement_id UUID;

ALTER TABLE reca_invoices ADD COLUMN credited_amount NUMERIC(15,2) NOT NULL DEFAULT 0;

CREATE TABLE reca_credit_notes (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID          NOT NULL,
    invoice_id          UUID          NOT NULL REFERENCES reca_invoices(id),
    placement_id        UUID,
    credit_note_number  VARCHAR(30)   NOT NULL,
    reason              TEXT          NOT NULL,
    subtotal            NUMERIC(15,2) NOT NULL,
    vat_amount          NUMERIC(15,2) NOT NULL,
    total               NUMERIC(15,2) NOT NULL CHECK (total > 0),
    issued_by           UUID,
    issued_by_name      VARCHAR(200),
    issued_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, credit_note_number)
);
CREATE INDEX idx_reca_credit_notes_invoice ON reca_credit_notes (tenant_id, invoice_id);
