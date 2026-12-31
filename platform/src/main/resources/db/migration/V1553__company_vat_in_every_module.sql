-- The company's VAT setting (invoicing_vat_settings) can count in every module that bills. This adds the switch, which is off for every company, and the VAT type on invoices and lines.
-- No invoice that exists changes: its vat_type stays empty, which means "made before the company was switched over". The status itself stays in invoicing_vat_settings only.
--
-- Way back: switch the companies off (UPDATE invoicing_vat_switch SET all_modules = FALSE), or go back to the code before this version, which reads none of this. To remove it, after
-- that and only while no invoice has a vat_type:
--   DELETE FROM hf_rls_tables WHERE table_name = 'invoicing_vat_switch'; DROP TABLE invoicing_vat_switch;
--   ALTER TABLE bk_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE trainprov_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE collagency_commission_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE reca_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE insbrok_commission_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE lp_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE booka_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE pay_fee_notes DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate;
--   ALTER TABLE fm_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason;
--   ALTER TABLE whse_billing_invoices DROP COLUMN vat_type, DROP COLUMN vat_reason, DROP COLUMN vat_rate, DROP COLUMN storage_vat_type, DROP COLUMN handling_vat_type;
--   ALTER TABLE booka_invoice_lines DROP COLUMN vat_type, DROP COLUMN vat_rate, DROP COLUMN vat_amount, DROP COLUMN vat_reason;
--   ALTER TABLE pay_fee_note_lines DROP COLUMN vat_type, DROP COLUMN vat_rate, DROP COLUMN vat_amount, DROP COLUMN vat_reason;
--   DELETE FROM flyway_schema_history WHERE version = '1553';

CREATE TABLE invoicing_vat_switch (
    tenant_id   UUID PRIMARY KEY REFERENCES tenants (id),
    all_modules BOOLEAN NOT NULL,
    changed_by  UUID,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE invoicing_vat_switch IS 'Companies whose VAT setting counts in every module that bills. No row: off. Holds no VAT status; that is invoicing_vat_settings';
INSERT INTO hf_rls_tables (table_name, module) VALUES ('invoicing_vat_switch', 'invoicing');
SELECT hf_rls_put('invoicing_vat_switch');

ALTER TABLE bk_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_bk_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_bk_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_bk_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE trainprov_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_trainprov_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_trainprov_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_trainprov_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE collagency_commission_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_collagency_commission_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_collagency_commission_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_collagency_commission_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE reca_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_reca_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_reca_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_reca_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE insbrok_commission_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_insbrok_commission_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_insbrok_commission_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_insbrok_commission_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE lp_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_lp_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_lp_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_lp_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE booka_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_booka_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_booka_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_booka_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE pay_fee_notes
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_pay_fee_notes_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_pay_fee_notes_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_pay_fee_notes_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE fm_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_fm_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_fm_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_fm_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE whse_billing_invoices
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_whse_billing_invoices_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED', 'MIXED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD COLUMN storage_vat_type VARCHAR(20) CONSTRAINT ck_whse_storage_vat_type CHECK (storage_vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED')),
    ADD COLUMN handling_vat_type VARCHAR(20) CONSTRAINT ck_whse_handling_vat_type CHECK (handling_vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED')),
    ADD CONSTRAINT ck_whse_billing_invoices_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL),
    ADD CONSTRAINT ck_whse_billing_invoices_no_vat CHECK (vat_type IS DISTINCT FROM 'NOT_REGISTERED' OR vat_amount = 0);
ALTER TABLE booka_invoice_lines
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_booka_invoice_lines_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_amount NUMERIC(15,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_booka_invoice_lines_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL);
ALTER TABLE pay_fee_note_lines
    ADD COLUMN vat_type VARCHAR(20) CONSTRAINT ck_pay_fee_note_lines_vat_type CHECK (vat_type IN ('STANDARD', 'ZERO_RATED', 'EXEMPT', 'NOT_REGISTERED')),
    ADD COLUMN vat_rate NUMERIC(5,2),
    ADD COLUMN vat_amount NUMERIC(15,2),
    ADD COLUMN vat_reason VARCHAR(300),
    ADD CONSTRAINT ck_pay_fee_note_lines_vat_lowered CHECK (vat_type NOT IN ('ZERO_RATED', 'EXEMPT') OR vat_reason IS NOT NULL);

COMMENT ON COLUMN bk_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN trainprov_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN collagency_commission_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN reca_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN insbrok_commission_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN lp_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN booka_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN pay_fee_notes.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN fm_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
COMMENT ON COLUMN whse_billing_invoices.vat_type IS 'How VAT was worked out; MIXED: the lines differ; empty: made before the company was switched over';
