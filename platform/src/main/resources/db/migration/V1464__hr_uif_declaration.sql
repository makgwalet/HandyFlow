-- HR audit 3.14: the UIF declaration file. The company's own UIF reference number, PAYE number and contact for the declaration.
--
-- Nothing is stored until a payroll configurer enters it, and no file can be made without it. Each change is kept with who and why.

CREATE TABLE IF NOT EXISTS hr_uif_declaration_settings (
    tenant_id        UUID         PRIMARY KEY REFERENCES tenants(id),
    uif_reference    VARCHAR(9)   NOT NULL CHECK (uif_reference ~ '^[0-9]{1,9}$'),
    paye_number      VARCHAR(10)  CHECK (paye_number ~ '^[0-9]{10}$'),
    contact_person   VARCHAR(30)  NOT NULL CHECK (char_length(btrim(contact_person)) >= 1),
    contact_phone    VARCHAR(16)  NOT NULL CHECK (char_length(btrim(contact_phone)) >= 1),
    contact_email    VARCHAR(50),
    set_by           UUID,
    set_at           TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_uif_declaration_settings_history (
    id           UUID       PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID       NOT NULL REFERENCES tenants(id),
    old_values   TEXT,
    new_values   TEXT,
    reason       TEXT       NOT NULL,
    changed_by   UUID,
    changed_at   TIMESTAMP  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_uif_declaration_settings_history ON hr_uif_declaration_settings_history (tenant_id, changed_at);

CREATE OR REPLACE FUNCTION hr_uif_declaration_settings_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The UIF declaration settings history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_uif_declaration_settings_history_locked ON hr_uif_declaration_settings_history;
CREATE TRIGGER trg_hr_uif_declaration_settings_history_locked BEFORE UPDATE OR DELETE ON hr_uif_declaration_settings_history
    FOR EACH ROW EXECUTE FUNCTION hr_uif_declaration_settings_history_locked();
