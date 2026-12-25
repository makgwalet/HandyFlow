-- V1503: patient credit notes (patch 1008, CLINIC-DEC-005). A credit note reduces what a patient owes on one visit (the visit's patient portion).
-- Append-only: a credit note is never edited or removed. Numbered per practice, no gaps promised, never reused.
-- Nothing changes for any practice until someone issues one. The books are NOT posted from here: the practice's accountant records the
-- matching entry (see docs/clinic/CLINIC_CHANGELOG.md). Running the script a second time changes nothing.

CREATE TABLE IF NOT EXISTS clinic_credit_notes (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL REFERENCES tenants(id),
    number      INTEGER       NOT NULL CHECK (number > 0),
    patient_id  UUID          NOT NULL REFERENCES clinic_patients(id),
    claim_id    UUID          NOT NULL REFERENCES clinic_claims(id),
    amount      NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    reason      VARCHAR(500)  NOT NULL CHECK (length(btrim(reason)) >= 10),
    issued_by   UUID          NOT NULL,
    issued_at   TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT uq_clinic_credit_note_number UNIQUE (tenant_id, number)
);
CREATE INDEX IF NOT EXISTS idx_clinic_credit_notes_patient ON clinic_credit_notes (tenant_id, patient_id, issued_at DESC);
CREATE INDEX IF NOT EXISTS idx_clinic_credit_notes_claim ON clinic_credit_notes (tenant_id, claim_id);

CREATE OR REPLACE FUNCTION clinic_credit_notes_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'clinic_credit_notes is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_clinic_credit_notes_append_only ON clinic_credit_notes;
CREATE TRIGGER trg_clinic_credit_notes_append_only
    BEFORE UPDATE OR DELETE ON clinic_credit_notes FOR EACH ROW EXECUTE FUNCTION clinic_credit_notes_append_only();

-- The right to issue one. Granted to every role that already holds CLINIC_PAYMENT_REVERSE (the Clinic Administrator tier), as V1500 did.
INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'CLINIC_CREDIT_NOTE_ISSUE', 'Issue a credit note that reduces what a patient owes on a visit', false, 'clinic', 'credit-note', 'MANAGE', 'FINANCIAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

WITH wanted AS (
    SELECT DISTINCT rp.role_id, np.id AS permission_id
    FROM permissions old
    JOIN role_permissions rp ON rp.permission_id = old.id
    JOIN permissions np ON np.name = 'CLINIC_CREDIT_NOTE_ISSUE'
    WHERE old.name = 'CLINIC_PAYMENT_REVERSE'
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
