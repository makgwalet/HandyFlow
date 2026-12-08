-- One tax document: when the practice is VAT registered the fee note IS the tax invoice (same number the client
-- sees). Credit notes now post to the ledger and reduce what the client owes, so two more values are allowed.
ALTER TABLE acc_tax_documents DROP CONSTRAINT IF EXISTS acc_tax_documents_ledger_effect_check;
ALTER TABLE acc_tax_documents ADD CONSTRAINT acc_tax_documents_ledger_effect_check
    CHECK (ledger_effect IN ('FEE_NOTE', 'NOT_POSTED', 'POSTED'));

ALTER TABLE acc_fee_notes DROP CONSTRAINT IF EXISTS acc_fee_notes_status_check;
ALTER TABLE acc_fee_notes ADD CONSTRAINT acc_fee_notes_status_check
    CHECK (status IN ('DRAFT','SENT','PARTIAL','PAID','OVERDUE','WRITTEN_OFF','CANCELLED','CREDITED'));
