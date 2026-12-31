-- Legal Practice posted each payment as debit debtors, credit income, and nothing when an invoice was issued. From now on a firm can switch to the right entries: debtors, income and VAT
-- when the invoice is issued, and bank against debtors when it is paid. This adds the switch (off for every firm), the rule each invoice used, and a row for each payment.
-- Nothing is posted or corrected here. Past wrong entries: docs/legalpractice/LEGAL_WRONG_ENTRIES.sql.
--
-- Way back: a firm goes to "no posting" (Legal Practice, Invoices, Ledger), never back to the old entries. The code before this version would post the old way again, also for invoices
-- that are already in the ledger, so do not go back to it while a firm is switched on:  SELECT DISTINCT tenant_id FROM lp_posting_changes WHERE rule = 'ISSUE';
-- To remove it when there are none:
--   DELETE FROM hf_rls_tables WHERE table_name IN ('lp_invoice_payments', 'lp_posting_changes'); DROP TABLE lp_invoice_payments; DROP TABLE lp_posting_changes;
--   ALTER TABLE lp_invoices DROP COLUMN posting_rule, DROP COLUMN written_off_on; ALTER TABLE lp_invoices DROP CONSTRAINT uq_lp_invoices_tenant_id;
--   ALTER TABLE pay_payments DROP COLUMN request_key;
--   DELETE FROM flyway_schema_history WHERE version = '1554';

ALTER TABLE lp_invoices
    ADD COLUMN posting_rule VARCHAR(10) CONSTRAINT ck_lp_invoices_posting_rule CHECK (posting_rule IN ('OLD', 'ISSUE', 'NONE')),
    ADD COLUMN written_off_on DATE,
    ADD CONSTRAINT uq_lp_invoices_tenant_id UNIQUE (tenant_id, id);
COMMENT ON COLUMN lp_invoices.posting_rule IS 'How the ledger got this invoice. ISSUE: when issued. OLD: income when paid (wrong). NONE: not posted. Empty: a draft';
UPDATE lp_invoices SET posting_rule = 'OLD' WHERE status <> 'DRAFT';

CREATE TABLE lp_posting_changes (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id                UUID NOT NULL REFERENCES tenants (id),
    rule                     VARCHAR(10) NOT NULL CHECK (rule IN ('ISSUE', 'NONE')),
    business_bank_account_id UUID,
    changed_by               UUID,
    changed_by_name          VARCHAR(255),
    changed_at               TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX idx_lp_posting_changes_tenant ON lp_posting_changes (tenant_id, changed_at DESC);
COMMENT ON TABLE lp_posting_changes IS 'What a firm chose for its ledger. The last row counts. No row: the old entries';
COMMENT ON COLUMN lp_posting_changes.business_bank_account_id IS 'Where money drawn from trust for a paid invoice arrives';

CREATE TABLE lp_invoice_payments (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES tenants (id),
    invoice_id       UUID NOT NULL,
    amount           NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    payment_date     DATE NOT NULL,
    bank_account_id  UUID,
    method           VARCHAR(30),
    reference        VARCHAR(100),
    request_key      VARCHAR(80),
    source           VARCHAR(10) NOT NULL DEFAULT 'CAPTURED' CHECK (source IN ('CAPTURED', 'LEDGER')),
    recorded_by      UUID,
    recorded_by_name VARCHAR(255),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_lp_invoice_payments_invoice FOREIGN KEY (tenant_id, invoice_id) REFERENCES lp_invoices (tenant_id, id)
);
CREATE UNIQUE INDEX uq_lp_invoice_payments_request ON lp_invoice_payments (tenant_id, request_key) WHERE request_key IS NOT NULL;
CREATE INDEX idx_lp_invoice_payments_invoice ON lp_invoice_payments (tenant_id, invoice_id);
COMMENT ON TABLE lp_invoice_payments IS 'Money a client paid on an invoice into the firm''s business account. Money drawn from trust is in lp_trust_transactions';
COMMENT ON COLUMN lp_invoice_payments.source IS 'LEDGER: made by V1554 from the old journal; payment_date is the day it was captured and the bank account is not known';

INSERT INTO hf_rls_tables (table_name, module) SELECT t, (SELECT module FROM hf_rls_tables WHERE table_name = 'lp_invoices') FROM unnest(ARRAY['lp_posting_changes', 'lp_invoice_payments']) t;
SELECT hf_rls_put('lp_posting_changes');
SELECT hf_rls_put('lp_invoice_payments');

-- Past payments, only where it is certain: the invoice took no money from trust, its number exists once in the firm, and the old journals add up to exactly what was paid.
WITH j AS (
    SELECT i.tenant_id, i.id AS invoice_id, i.amount_paid, e.entry_date, e.created_at, e.total_debit, substring(e.source_key FROM 31)::uuid AS payment_id,
           sum(e.total_debit) OVER (PARTITION BY i.id) AS posted
      FROM lp_invoices i JOIN acc_journal_entries e ON e.tenant_id = i.tenant_id AND e.reference = i.invoice_number AND e.status = 'POSTED' AND e.deleted_at IS NULL
       AND e.source_key ~ '^legalpractice:payment-revenue:[0-9a-f-]{36}$'
     WHERE NOT EXISTS (SELECT 1 FROM lp_trust_transactions t WHERE t.invoice_id = i.id)
       AND NOT EXISTS (SELECT 1 FROM lp_invoices o WHERE o.tenant_id = i.tenant_id AND o.invoice_number = i.invoice_number AND o.id <> i.id)
)
INSERT INTO lp_invoice_payments (id, tenant_id, invoice_id, amount, payment_date, source, created_at)
SELECT payment_id, tenant_id, invoice_id, total_debit, entry_date, 'LEDGER', created_at FROM j WHERE posted = amount_paid;

-- Payroll Bureau: the same request twice is one payment.
ALTER TABLE pay_payments ADD COLUMN request_key VARCHAR(80);
CREATE UNIQUE INDEX uq_pay_payments_request ON pay_payments (tenant_id, request_key) WHERE request_key IS NOT NULL;
