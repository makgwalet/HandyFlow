-- Journals pointed at the wrong period table. V59 renamed acc_periods to prac_periods, and the foreign key on prac_journals followed that
-- rename, but the code (AccPeriod) uses acc_periods, which V158 created again. Every journal save therefore broke the foreign key.
-- NOT VALID keeps any existing rows as they are; new rows are checked against acc_periods.
ALTER TABLE prac_journals DROP CONSTRAINT IF EXISTS acc_journals_period_id_fkey;
ALTER TABLE prac_journals ADD CONSTRAINT prac_journals_period_id_fkey FOREIGN KEY (period_id) REFERENCES acc_periods (id) NOT VALID;
