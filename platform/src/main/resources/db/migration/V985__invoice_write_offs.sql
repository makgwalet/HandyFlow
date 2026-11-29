-- Bad-debt write-offs: asked for by one person, approved by another (maker-checker).
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS written_off_amount    NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS written_off_recovered NUMERIC(15,2) NOT NULL DEFAULT 0;

ALTER TABLE invoices DROP CONSTRAINT IF EXISTS chk_invoices_status;
ALTER TABLE invoices ADD CONSTRAINT chk_invoices_status
    CHECK (status IN ('DRAFT','ISSUED','PARTIALLY_PAID','PAID','OVERPAID','OVERDUE','CANCELLED','WRITTEN_OFF'));

CREATE TABLE IF NOT EXISTS invoice_write_offs (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    invoice_id      UUID NOT NULL REFERENCES invoices(id),
    seq             INTEGER NOT NULL,                       -- 1, 2, ... per invoice (partial write-offs): the posting key is invoice-writeoff:{invoice}:{seq}
    amount          NUMERIC(15,2) NOT NULL,                 -- VAT inclusive
    vat_amount      NUMERIC(15,2) NOT NULL DEFAULT 0,       -- the VAT in it that is claimed back (0 when no relief)
    relief_claimed  BOOLEAN NOT NULL DEFAULT FALSE,
    relief_note     VARCHAR(300),                           -- why no relief, when none
    debt_sold       BOOLEAN NOT NULL DEFAULT FALSE,
    reason          VARCHAR(500) NOT NULL,
    status          VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',   -- REQUESTED | APPROVED | REJECTED | REVERSED
    requested_by    UUID,
    requested_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_note   VARCHAR(500),
    written_off_on  DATE,                                   -- the business day it was approved: the journal's date
    recovered       NUMERIC(15,2) NOT NULL DEFAULT 0,
    recovered_vat   NUMERIC(15,2) NOT NULL DEFAULT 0,
    version         BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_invoice_write_offs_status CHECK (status IN ('REQUESTED','APPROVED','REJECTED','REVERSED')),
    CONSTRAINT uq_invoice_write_offs_seq UNIQUE (invoice_id, seq)
);
CREATE INDEX IF NOT EXISTS idx_invoice_write_offs_tenant ON invoice_write_offs (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_invoice_write_offs_invoice ON invoice_write_offs (tenant_id, invoice_id);

-- One row per company: how it accounts for VAT and how long it has to claim bad-debt relief.
CREATE TABLE IF NOT EXISTS invoice_write_off_settings (
    tenant_id          UUID PRIMARY KEY,
    vat_payments_basis BOOLEAN NOT NULL DEFAULT FALSE,      -- payments-basis vendors get no relief
    relief_years       INTEGER NOT NULL DEFAULT 5,          -- to be confirmed with a tax adviser
    updated_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
