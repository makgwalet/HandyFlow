-- HR audit 3.2 (part): keep the remuneration UIF was worked out on with each payslip, so the UIF declaration file does not have to derive it.
-- Empty on payslips made before this; nothing is changed or back-filled. Finalised payslips are not edited.
ALTER TABLE hr_payslips ADD COLUMN IF NOT EXISTS uif_base NUMERIC(15,2);
ALTER TABLE hr_payslips DROP CONSTRAINT IF EXISTS hr_payslips_uif_base_check;
ALTER TABLE hr_payslips ADD CONSTRAINT hr_payslips_uif_base_check CHECK (uif_base IS NULL OR uif_base >= 0);
