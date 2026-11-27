-- Year-to-date PAYE averaging for the bureau. Each client chooses; PERIODIC (the old way) stays the default so no existing figure changes.

ALTER TABLE pay_clients ADD COLUMN IF NOT EXISTS paye_method VARCHAR(10) NOT NULL DEFAULT 'PERIODIC';
ALTER TABLE pay_clients DROP CONSTRAINT IF EXISTS ck_pay_clients_paye_method;
ALTER TABLE pay_clients ADD CONSTRAINT ck_pay_clients_paye_method CHECK (paye_method IN ('PERIODIC','AVERAGING'));

-- What each payslip contributes to the next period's year to date: its regular taxable pay (per period) and the PAYE on regular pay.
-- Null on payslips made before this change, which averaging therefore never relies on.
ALTER TABLE pay_payslips ADD COLUMN IF NOT EXISTS regular_taxable NUMERIC(15,2);
ALTER TABLE pay_payslips ADD COLUMN IF NOT EXISTS paye_regular    NUMERIC(15,2);
ALTER TABLE pay_payslips ADD COLUMN IF NOT EXISTS paye_periodic   NUMERIC(15,2);
