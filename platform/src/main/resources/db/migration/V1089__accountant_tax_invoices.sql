-- V1089: tax invoices and credit notes as their own, immutable documents, switched OFF until the practice confirms.
--
-- The practice's billing document today is the fee note. A VAT tax invoice is a different legal document, issued only
-- by a VAT-registered vendor. Nothing here is on by default: a practice must confirm it is VAT registered, have a valid
-- VAT number on its profile, and have an APPROVED VAT_INVOICE rule set in force (V1088) before the first invoice.
--
-- A tax invoice is issued from an existing fee note and copies its lines. The fee note already posts revenue and VAT
-- output to the ledger, so a tax invoice does not post again. A credit note is recorded and numbered but is NOT yet
-- posted to the ledger or applied to the fee note balance; each row says so in ledger_effect.
-- Issued documents cannot be updated or deleted (trigger). Numbers are sequential per tenant and document type.
--
-- Two partner-only permissions, like V1084 and V1088: roles that hold ACCOUNTANT_SIGNOFF get them, Administrators do not.
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_BILLING_CONFIG',     'Confirm the practice''s VAT registration and switch tax invoices on or off'),
    (gen_random_uuid(), 'ACCOUNTANT_TAX_INVOICE_ISSUE', 'Issue a VAT tax invoice from a fee note, and issue credit notes against tax invoices')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key,
       resource = v.resource,
       verb = v.verb,
       sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person,
       grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_BILLING_CONFIG',    'accountant', 'billing_config', 'CONFIGURE', 'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_TAX_INVOICE_ISSUE', 'accountant', 'tax_invoice',    'ISSUE',     'FINANCIAL', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'
  JOIN permissions np ON np.name IN ('ACCOUNTANT_BILLING_CONFIG', 'ACCOUNTANT_TAX_INVOICE_ISSUE')
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS acc_billing_settings (
    tenant_id            UUID PRIMARY KEY,
    vat_registered       BOOLEAN NOT NULL DEFAULT false,
    tax_invoices_enabled BOOLEAN NOT NULL DEFAULT false,
    confirmation_note    VARCHAR(500),
    confirmed_by         UUID,
    confirmed_at         TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS acc_tax_document_sequences (
    tenant_id UUID NOT NULL,
    doc_type  VARCHAR(12) NOT NULL,
    last_seq  INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, doc_type)
);

CREATE TABLE IF NOT EXISTS acc_tax_documents (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id            UUID NOT NULL,
    client_id            UUID NOT NULL REFERENCES acc_clients (id),
    doc_type             VARCHAR(12) NOT NULL CHECK (doc_type IN ('TAX_INVOICE', 'CREDIT_NOTE')),
    doc_number           VARCHAR(20) NOT NULL,
    issue_date           DATE NOT NULL,
    fee_note_id          UUID REFERENCES acc_fee_notes (id),
    original_document_id UUID REFERENCES acc_tax_documents (id),
    supplier_name        VARCHAR(200) NOT NULL,
    supplier_vat_number  VARCHAR(15) NOT NULL,
    supplier_address     VARCHAR(400) NOT NULL,
    recipient_name       VARCHAR(200) NOT NULL,
    recipient_vat_number VARCHAR(15),
    recipient_address    VARCHAR(400) NOT NULL,
    subtotal             NUMERIC(15, 2) NOT NULL,
    vat_amount           NUMERIC(15, 2) NOT NULL,
    total                NUMERIC(15, 2) NOT NULL,
    reason               VARCHAR(500),
    ledger_effect        VARCHAR(12) NOT NULL CHECK (ledger_effect IN ('FEE_NOTE', 'NOT_POSTED')),
    issued_by            UUID,
    issued_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((doc_type = 'CREDIT_NOTE') = (original_document_id IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_acc_tax_documents_number ON acc_tax_documents (tenant_id, doc_type, doc_number);
CREATE UNIQUE INDEX IF NOT EXISTS uq_acc_tax_documents_fee_note ON acc_tax_documents (tenant_id, fee_note_id) WHERE doc_type = 'TAX_INVOICE';
CREATE INDEX IF NOT EXISTS idx_acc_tax_documents_client ON acc_tax_documents (tenant_id, client_id, issue_date);

CREATE TABLE IF NOT EXISTS acc_tax_document_lines (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL REFERENCES acc_tax_documents (id),
    line_order  INTEGER NOT NULL,
    description VARCHAR(500) NOT NULL,
    quantity    NUMERIC(10, 2) NOT NULL,
    unit_price  NUMERIC(12, 2) NOT NULL,
    vat_rate    NUMERIC(5, 2) NOT NULL,
    amount      NUMERIC(15, 2) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_acc_tax_document_lines_doc ON acc_tax_document_lines (document_id, line_order);

CREATE OR REPLACE FUNCTION acc_tax_documents_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'An issued tax invoice or credit note cannot be changed or deleted. Issue a credit note instead.';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_acc_tax_documents_immutable ON acc_tax_documents;
CREATE TRIGGER trg_acc_tax_documents_immutable BEFORE UPDATE OR DELETE ON acc_tax_documents
    FOR EACH ROW EXECUTE FUNCTION acc_tax_documents_immutable();
DROP TRIGGER IF EXISTS trg_acc_tax_document_lines_immutable ON acc_tax_document_lines;
CREATE TRIGGER trg_acc_tax_document_lines_immutable BEFORE UPDATE OR DELETE ON acc_tax_document_lines
    FOR EACH ROW EXECUTE FUNCTION acc_tax_documents_immutable();
