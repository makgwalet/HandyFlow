-- Patient refunds (patch 1000, CLINIC-DEC-005): money handed back to a patient against one of their own payments.
-- Append-only, like the other clinic money tables: a refund is never edited or removed; a mistaken refund is answered with a note
-- and a correcting entry in the books, not by changing this row. The payment itself and its links to visits are not touched.
-- The ledger posting (Dr Accounts Receivable, Cr the bank account the money left) is made by the application and queued in
-- Accounting's posting problems if it fails, so no journal id is kept here.

CREATE TABLE IF NOT EXISTS clinic_patient_refunds (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL REFERENCES tenants(id),
    payment_id       UUID          NOT NULL REFERENCES clinic_payments(id),
    patient_id       UUID          NOT NULL REFERENCES clinic_patients(id),
    amount           NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    bank_account_id  UUID          NOT NULL,
    reason           VARCHAR(500)  NOT NULL CHECK (length(btrim(reason)) >= 10),
    refunded_by      UUID          NOT NULL,
    refunded_at      TIMESTAMP     NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_clinic_patient_refunds_payment ON clinic_patient_refunds (tenant_id, payment_id);
CREATE INDEX IF NOT EXISTS idx_clinic_patient_refunds_patient ON clinic_patient_refunds (tenant_id, patient_id, refunded_at DESC);

CREATE OR REPLACE FUNCTION clinic_patient_refunds_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'clinic_patient_refunds is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_clinic_patient_refunds_append_only ON clinic_patient_refunds;
CREATE TRIGGER trg_clinic_patient_refunds_append_only
    BEFORE UPDATE OR DELETE ON clinic_patient_refunds FOR EACH ROW EXECUTE FUNCTION clinic_patient_refunds_append_only();
