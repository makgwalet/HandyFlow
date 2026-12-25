-- V1501: where the money handed back came from (patch 1005). A refund (V1499) is split into parts: the part that was money on
-- account (claim_id empty) and the parts taken off visits the payment had been linked to (one row per visit, newest visit first).
-- Only the parts taken off visits put a visit's balance back up; money on account was not paying any visit.
--
-- Append-only, like the refund itself. Refunds recorded before this patch have no parts and are NOT counted: they stay on the
-- account as information only, exactly as before. Nothing is changed on the day this runs.

CREATE TABLE IF NOT EXISTS clinic_patient_refund_parts (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL REFERENCES tenants(id),
    refund_id   UUID          NOT NULL REFERENCES clinic_patient_refunds(id),
    payment_id  UUID          NOT NULL REFERENCES clinic_payments(id),
    patient_id  UUID          NOT NULL REFERENCES clinic_patients(id),
    claim_id    UUID          REFERENCES clinic_claims(id),
    amount      NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    created_at  TIMESTAMP     NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_clinic_refund_parts_refund  ON clinic_patient_refund_parts (tenant_id, refund_id);
CREATE INDEX IF NOT EXISTS idx_clinic_refund_parts_payment ON clinic_patient_refund_parts (tenant_id, payment_id);
CREATE INDEX IF NOT EXISTS idx_clinic_refund_parts_claim   ON clinic_patient_refund_parts (tenant_id, claim_id) WHERE claim_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_clinic_refund_parts_patient ON clinic_patient_refund_parts (tenant_id, patient_id);

CREATE OR REPLACE FUNCTION clinic_patient_refund_parts_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'clinic_patient_refund_parts is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_clinic_patient_refund_parts_append_only ON clinic_patient_refund_parts;
CREATE TRIGGER trg_clinic_patient_refund_parts_append_only
    BEFORE UPDATE OR DELETE ON clinic_patient_refund_parts FOR EACH ROW EXECUTE FUNCTION clinic_patient_refund_parts_append_only();
