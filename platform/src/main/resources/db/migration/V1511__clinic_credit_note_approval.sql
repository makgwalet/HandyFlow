-- V1511: a second person approves every patient credit note (patch 1022, owner decision 26 Dec 2026: always, Practice Manager and Clinic Administrator).
-- A credit note is now ASKED for first. Nothing changes on the account until a different person approves, and then the credit note is issued exactly as before
-- (numbered, never edited, never removed). Credit notes issued before this patch are untouched. Running the script a second time changes nothing.

CREATE TABLE IF NOT EXISTS clinic_credit_note_requests (
    id             UUID PRIMARY KEY,
    tenant_id      UUID          NOT NULL REFERENCES tenants(id),
    patient_id     UUID          NOT NULL REFERENCES clinic_patients(id),
    claim_id       UUID          NOT NULL REFERENCES clinic_claims(id),
    amount         NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    reason         VARCHAR(500)  NOT NULL CHECK (length(btrim(reason)) >= 10),
    requested_by   UUID          NOT NULL,
    requested_at   TIMESTAMP     NOT NULL DEFAULT now(),
    status         VARCHAR(10)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    decided_by     UUID,
    decided_at     TIMESTAMP,
    decision_note  VARCHAR(500),
    credit_note_id UUID REFERENCES clinic_credit_notes(id),
    CONSTRAINT chk_ccnr_decided CHECK ((status = 'PENDING' AND decided_by IS NULL AND decided_at IS NULL) OR (status <> 'PENDING' AND decided_by IS NOT NULL AND decided_at IS NOT NULL)),
    CONSTRAINT chk_ccnr_second_person CHECK (status NOT IN ('APPROVED', 'REJECTED') OR decided_by <> requested_by),
    CONSTRAINT chk_ccnr_withdrawn CHECK (status <> 'WITHDRAWN' OR decided_by = requested_by),
    CONSTRAINT chk_ccnr_credit_note CHECK ((status = 'APPROVED') = (credit_note_id IS NOT NULL)),
    CONSTRAINT chk_ccnr_reject_note CHECK (status <> 'REJECTED' OR length(btrim(COALESCE(decision_note, ''))) >= 10)
);
CREATE INDEX IF NOT EXISTS idx_ccnr_status ON clinic_credit_note_requests (tenant_id, status, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_ccnr_patient ON clinic_credit_note_requests (tenant_id, patient_id, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_ccnr_claim ON clinic_credit_note_requests (tenant_id, claim_id) WHERE status = 'PENDING';

-- What was asked for never changes, a decision is final, and nothing is deleted.
CREATE OR REPLACE FUNCTION clinic_credit_note_requests_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A credit note request cannot be deleted.' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.patient_id IS DISTINCT FROM OLD.patient_id
       OR NEW.claim_id IS DISTINCT FROM OLD.claim_id OR NEW.amount IS DISTINCT FROM OLD.amount OR NEW.reason IS DISTINCT FROM OLD.reason
       OR NEW.requested_by IS DISTINCT FROM OLD.requested_by OR NEW.requested_at IS DISTINCT FROM OLD.requested_at THEN
        RAISE EXCEPTION 'A credit note request cannot be changed.' USING ERRCODE = '23514';
    END IF;
    IF OLD.status <> 'PENDING' THEN
        RAISE EXCEPTION 'A decided credit note request cannot be changed.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_clinic_credit_note_requests_guard ON clinic_credit_note_requests;
CREATE TRIGGER trg_clinic_credit_note_requests_guard BEFORE UPDATE OR DELETE ON clinic_credit_note_requests FOR EACH ROW EXECUTE FUNCTION clinic_credit_note_requests_guard();

-- Who approved a credit note. Empty on the ones issued before this patch.
ALTER TABLE clinic_credit_notes ADD COLUMN IF NOT EXISTS approved_by UUID;

-- The right to approve. Granted to every role that already holds CLINIC_REPORT_READ (the Practice Manager and Clinic Administrator tier), as V1500 and V1503 did.
INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'CLINIC_CREDIT_NOTE_APPROVE', 'Approve or turn down a credit note that someone else asked for', false, 'clinic', 'credit-note-approval', 'MANAGE', 'FINANCIAL', true, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

WITH wanted AS (
    SELECT DISTINCT rp.role_id, np.id AS permission_id
    FROM permissions old
    JOIN role_permissions rp ON rp.permission_id = old.id
    JOIN permissions np ON np.name = 'CLINIC_CREDIT_NOTE_APPROVE'
    WHERE old.name = 'CLINIC_REPORT_READ'
),
granted AS (
    INSERT INTO role_permissions (role_id, permission_id)
    SELECT w.role_id, w.permission_id
    FROM wanted w
    WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = w.role_id AND x.permission_id = w.permission_id)
    RETURNING role_id
)
UPDATE tenants t
SET token_version = t.token_version + 1
WHERE t.id IN (SELECT r.tenant_id FROM roles r WHERE r.id IN (SELECT role_id FROM granted));
