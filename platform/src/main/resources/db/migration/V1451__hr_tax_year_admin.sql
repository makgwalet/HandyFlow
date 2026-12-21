-- HR audit 2.5: a new tax year is entered as a DRAFT and approved by a second person.
--
-- 1. Who prepared a year, and when. The approver must be someone else (checked by the application).
-- 2. An APPROVED year is never edited in place. The figures of an approved year, and its brackets and rebates, cannot be changed or deleted.
--    A correction is a deliberate new migration that switches these triggers off for that statement, so it is visible in review.
--
-- Nothing here loads any year's figures. The 2028 year is entered once SARS publishes it.

ALTER TABLE hr_statutory_tax_years ADD COLUMN IF NOT EXISTS prepared_by UUID;
ALTER TABLE hr_statutory_tax_years ADD COLUMN IF NOT EXISTS prepared_at TIMESTAMP;

CREATE OR REPLACE FUNCTION hr_tax_year_locked() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status = 'APPROVED' THEN
            RAISE EXCEPTION 'Tax year % is approved and cannot be deleted.', OLD.tax_year USING ERRCODE = '23514';
        END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'APPROVED' THEN
        RAISE EXCEPTION 'Tax year % is approved and cannot be changed.', OLD.tax_year USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_tax_year_locked ON hr_statutory_tax_years;
CREATE TRIGGER trg_hr_tax_year_locked BEFORE UPDATE OR DELETE ON hr_statutory_tax_years
    FOR EACH ROW EXECUTE FUNCTION hr_tax_year_locked();

CREATE OR REPLACE FUNCTION hr_tax_lines_locked() RETURNS trigger AS $$
DECLARE
    y INT;
BEGIN
    y := CASE WHEN TG_OP = 'INSERT' THEN NEW.tax_year ELSE OLD.tax_year END;
    IF EXISTS (SELECT 1 FROM hr_statutory_tax_years WHERE tax_year = y AND status = 'APPROVED') THEN
        RAISE EXCEPTION 'Tax year % is approved: its brackets and rebates cannot be changed.', y USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_tax_tables_locked ON hr_tax_tables;
CREATE TRIGGER trg_hr_tax_tables_locked BEFORE INSERT OR UPDATE OR DELETE ON hr_tax_tables
    FOR EACH ROW EXECUTE FUNCTION hr_tax_lines_locked();

DROP TRIGGER IF EXISTS trg_hr_tax_rebates_locked ON hr_tax_rebates;
CREATE TRIGGER trg_hr_tax_rebates_locked BEFORE INSERT OR UPDATE OR DELETE ON hr_tax_rebates
    FOR EACH ROW EXECUTE FUNCTION hr_tax_lines_locked();
