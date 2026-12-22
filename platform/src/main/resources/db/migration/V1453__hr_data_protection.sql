-- HR audit 2.7: sensitive HR data kept encrypted, and a retention period for people who have left.
--
-- Nothing is encrypted by this script (the key lives outside the database). It makes room for encrypted values: the columns that will hold
-- them become TEXT, the race check goes (a coded value cannot be checked here), and disability becomes text so it can be encrypted too.
-- Existing rows keep reading as they are until the platform administrator runs "Encrypt existing records".
-- Issued tax certificates are never edited, so the ones already issued keep their plain text; new ones are encrypted when they are issued.
--
-- ID numbers are looked up for duplicates through a keyed hash (id_number_hash) instead of the number itself.
--
-- Retention: a company may set how many years after leaving it keeps a person's identity details (never fewer than 5).
-- Until it does, nothing is ever anonymised. Each change of the period is kept in an append-only history.

-- ── Employees ────────────────────────────────────────────────────────────────────────────────────────────────────────────────────
DROP INDEX IF EXISTS idx_hr_employees_id_number;
DROP INDEX IF EXISTS idx_hr_employees_passport;

ALTER TABLE hr_employees ALTER COLUMN id_number           TYPE TEXT;
ALTER TABLE hr_employees ALTER COLUMN tax_number          TYPE TEXT;
ALTER TABLE hr_employees ALTER COLUMN passport_number     TYPE TEXT;
ALTER TABLE hr_employees ALTER COLUMN bank_account_number TYPE TEXT;
ALTER TABLE hr_employees ALTER COLUMN race                TYPE TEXT;

DO $$
DECLARE c RECORD;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'hr_employees'::regclass AND contype = 'c' AND pg_get_constraintdef(oid) ILIKE '%race%' LOOP
        EXECUTE format('ALTER TABLE hr_employees DROP CONSTRAINT %I', c.conname);
    END LOOP;
    IF (SELECT data_type FROM information_schema.columns WHERE table_name = 'hr_employees' AND column_name = 'disability') = 'boolean' THEN
        ALTER TABLE hr_employees ALTER COLUMN disability DROP DEFAULT;
        ALTER TABLE hr_employees ALTER COLUMN disability TYPE TEXT USING (CASE WHEN disability THEN 'true' ELSE 'false' END);
        ALTER TABLE hr_employees ALTER COLUMN disability SET DEFAULT 'false';
    END IF;
END $$;

ALTER TABLE hr_employees ADD COLUMN IF NOT EXISTS id_number_hash VARCHAR(64);
ALTER TABLE hr_employees ADD COLUMN IF NOT EXISTS anonymised_at  TIMESTAMP;
ALTER TABLE hr_employees ADD COLUMN IF NOT EXISTS anonymised_by  UUID;
CREATE INDEX IF NOT EXISTS idx_hr_employees_id_hash ON hr_employees (tenant_id, id_number_hash)
    WHERE id_number_hash IS NOT NULL AND deleted_at IS NULL;

-- ── Other places the same details are kept ────────────────────────────────────────────────────────────────────────────────────────
ALTER TABLE hr_tax_certificates   ALTER COLUMN id_number       TYPE TEXT;
ALTER TABLE hr_tax_certificates   ALTER COLUMN tax_number      TYPE TEXT;
ALTER TABLE hr_tax_certificates   ALTER COLUMN passport_number TYPE TEXT;
ALTER TABLE hr_pay_run_payments   ALTER COLUMN account_number  TYPE TEXT;
ALTER TABLE hr_employee_relatives ALTER COLUMN phone   TYPE TEXT;
ALTER TABLE hr_employee_relatives ALTER COLUMN email   TYPE TEXT;
ALTER TABLE hr_employee_relatives ALTER COLUMN address TYPE TEXT;
ALTER TABLE hr_employee_relatives ALTER COLUMN notes   TYPE TEXT;

-- ── Retention ────────────────────────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS hr_retention_settings (
    tenant_id       UUID        PRIMARY KEY REFERENCES tenants(id),
    retention_years INT         NOT NULL CHECK (retention_years >= 5 AND retention_years <= 50),
    set_by          UUID,
    set_at          TIMESTAMP   NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_retention_history (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID        NOT NULL REFERENCES tenants(id),
    old_years   INT,
    new_years   INT,
    reason      VARCHAR(500) NOT NULL,
    set_by      UUID        NOT NULL,
    set_at      TIMESTAMP   NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_retention_history_tenant ON hr_retention_history (tenant_id, set_at DESC);

CREATE OR REPLACE FUNCTION hr_retention_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The history of retention changes cannot be edited or deleted.';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_hr_retention_history_locked ON hr_retention_history;
CREATE TRIGGER trg_hr_retention_history_locked BEFORE UPDATE OR DELETE ON hr_retention_history
    FOR EACH ROW EXECUTE FUNCTION hr_retention_history_locked();
