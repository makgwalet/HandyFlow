-- Bookkeeping, Training Provider and Warehousing added a payment to the invoice's total and kept nothing else, and never told the ledger. Each payment is now a row, with its day, bank
-- account and reference, and can be reversed. Whether it is posted is decided for each module by handyflow.payments.post-modules (nothing until it is set).
-- Nothing is filled in from the past: only the totals were kept, not the payments. What is wrong in the ledger today: docs/platform/PAYMENTS_NOT_POSTED.sql.
-- Collections Agency waits for the decision on commission that is kept back.
--
-- Way back: take the module out of handyflow.payments.post-modules. To remove the tables (this loses the payments; the invoices keep their totals):
--   DELETE FROM hf_rls_tables WHERE table_name IN ('bk_invoice_payments', 'trainprov_invoice_payments', 'whse_invoice_payments');
--   DROP TABLE bk_invoice_payments; DROP TABLE trainprov_invoice_payments; DROP TABLE whse_invoice_payments;
--   DELETE FROM flyway_schema_history WHERE version = '1555';
DO $$
DECLARE m RECORD;
BEGIN
    FOR m IN SELECT * FROM (VALUES ('bk', 'bk_invoices'), ('trainprov', 'trainprov_invoices'), ('whse', 'whse_billing_invoices')) v (prefix, invoices) LOOP
        EXECUTE format($f$
            CREATE TABLE %1$I (
                id                         UUID PRIMARY KEY,
                tenant_id                  UUID NOT NULL REFERENCES tenants (id),
                invoice_id                 UUID NOT NULL REFERENCES %2$I (id),
                amount                     NUMERIC(15,2) NOT NULL CHECK (amount > 0),
                paid_on                    DATE NOT NULL,
                bank_account_id            UUID,
                method                     VARCHAR(30),
                reference                  VARCHAR(100),
                request_key                VARCHAR(80) NOT NULL,
                to_ledger                  BOOLEAN NOT NULL,
                recorded_by                UUID,
                recorded_by_name           VARCHAR(255),
                created_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
                reversal_reason            VARCHAR(500),
                reversal_requested_by      UUID,
                reversal_requested_by_name VARCHAR(255),
                reversal_requested_at      TIMESTAMPTZ,
                reversed_by                UUID,
                reversed_by_name           VARCHAR(255),
                reversed_at                TIMESTAMPTZ,
                CONSTRAINT %3$I UNIQUE (tenant_id, request_key),
                CONSTRAINT %4$I CHECK (reversal_requested_at IS NULL AND reversed_at IS NULL OR reversal_reason IS NOT NULL)
            )$f$, m.prefix || '_invoice_payments', m.invoices, 'uq_' || m.prefix || '_invoice_payments_request', 'ck_' || m.prefix || '_invoice_payments_reason');
        EXECUTE format('CREATE INDEX %I ON %I (tenant_id, invoice_id)', 'idx_' || m.prefix || '_invoice_payments_invoice', m.prefix || '_invoice_payments');
        EXECUTE format('COMMENT ON COLUMN %I.to_ledger IS %L', m.prefix || '_invoice_payments',
                       'The module posted payments when this one was recorded. False: it is history for the ledger and only an approved journal corrects it');
        INSERT INTO hf_rls_tables (table_name, module) SELECT m.prefix || '_invoice_payments', module FROM hf_rls_tables WHERE table_name = m.invoices;
        PERFORM hf_rls_put(m.prefix || '_invoice_payments');
    END LOOP;
END $$;
