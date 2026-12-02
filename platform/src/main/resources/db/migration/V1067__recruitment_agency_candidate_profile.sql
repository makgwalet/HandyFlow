-- Recruitment Agency: a structured candidate profile, so a recruiter can judge a candidate without opening the CV.
-- Deliberately NOT collected: ID number, date of birth, race, gender, marital status (POPIA data minimisation and the
-- Employment Equity Act; the agency does not need them to match a candidate and the employer collects what it needs itself).

ALTER TABLE reca_candidates ADD COLUMN summary                TEXT;
ALTER TABLE reca_candidates ADD COLUMN city                   VARCHAR(100);
ALTER TABLE reca_candidates ADD COLUMN province               VARCHAR(50);
ALTER TABLE reca_candidates ADD COLUMN willing_to_relocate    BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE reca_candidates ADD COLUMN notice_period          VARCHAR(20)
    CHECK (notice_period IS NULL OR notice_period IN ('IMMEDIATE', 'ONE_WEEK', 'TWO_WEEKS', 'ONE_MONTH', 'TWO_MONTHS', 'THREE_MONTHS_PLUS'));
ALTER TABLE reca_candidates ADD COLUMN expected_salary        NUMERIC(15,2) CHECK (expected_salary IS NULL OR expected_salary >= 0); -- per month, rand
ALTER TABLE reca_candidates ADD COLUMN work_authorisation     VARCHAR(25)
    CHECK (work_authorisation IS NULL OR work_authorisation IN ('SA_CITIZEN', 'PERMANENT_RESIDENT', 'WORK_PERMIT', 'NEEDS_PERMIT'));
ALTER TABLE reca_candidates ADD COLUMN work_permit_expires_on DATE;
ALTER TABLE reca_candidates ADD COLUMN highest_qualification  VARCHAR(150);
ALTER TABLE reca_candidates ADD COLUMN years_experience       INTEGER CHECK (years_experience IS NULL OR (years_experience >= 0 AND years_experience <= 60));
ALTER TABLE reca_candidates ADD COLUMN linkedin_url           VARCHAR(255);
