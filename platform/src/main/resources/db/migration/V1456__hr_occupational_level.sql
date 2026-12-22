-- HR audit 3.14: an occupational level on each employee, for the Employment Equity workforce profile.
-- Blank until HR sets it; nothing else reads it. Not a sensitive detail on its own, so it is stored as plain text.
ALTER TABLE hr_employees ADD COLUMN IF NOT EXISTS occupational_level VARCHAR(30);
ALTER TABLE hr_employees DROP CONSTRAINT IF EXISTS ck_hr_employees_occ_level;
ALTER TABLE hr_employees ADD CONSTRAINT ck_hr_employees_occ_level CHECK (occupational_level IS NULL OR occupational_level IN
    ('TOP_MANAGEMENT','SENIOR_MANAGEMENT','PROFESSIONAL_MID','SKILLED_TECHNICAL','SEMI_SKILLED','UNSKILLED','TEMPORARY'));
