-- Recruitment Agency Phase 7d: Sunday and public-holiday premiums for temps. 1.00 means no premium, which is what every existing
-- assignment keeps. Hours on those days are paid and billed at the premium and do not count towards the weekly overtime threshold.
ALTER TABLE reca_temp_assignments
    ADD COLUMN sunday_pay_mult    NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (sunday_pay_mult BETWEEN 1 AND 3),
    ADD COLUMN sunday_bill_mult   NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (sunday_bill_mult BETWEEN 1 AND 3),
    ADD COLUMN holiday_pay_mult   NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (holiday_pay_mult BETWEEN 1 AND 3),
    ADD COLUMN holiday_bill_mult  NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (holiday_bill_mult BETWEEN 1 AND 3);

-- holiday_mask: one bit per weekday (Monday = 1 ... Sunday = 64) for days the agency marks as public holidays on top of the built-in calendar
-- (a one-off holiday such as an election day). sunday_hours / holiday_hours are frozen at approval with the amounts.
ALTER TABLE reca_timesheets
    ADD COLUMN holiday_mask  INT NOT NULL DEFAULT 0 CHECK (holiday_mask BETWEEN 0 AND 127),
    ADD COLUMN sunday_hours  NUMERIC(6,2),
    ADD COLUMN holiday_hours NUMERIC(6,2);
