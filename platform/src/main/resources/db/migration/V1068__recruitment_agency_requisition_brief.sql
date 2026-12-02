-- Recruitment Agency: a full job brief on each requisition, so candidates and recruiters do not have to ask the basics,
-- plus the agency's private-employment-agency registration number and a record of who confirmed advert wording.

ALTER TABLE reca_requisitions ADD COLUMN requirements             TEXT;
ALTER TABLE reca_requisitions ADD COLUMN must_have_skills         TEXT;
ALTER TABLE reca_requisitions ADD COLUMN nice_to_have_skills      TEXT;
ALTER TABLE reca_requisitions ADD COLUMN min_experience_years     INTEGER CHECK (min_experience_years IS NULL OR (min_experience_years >= 0 AND min_experience_years <= 60));
ALTER TABLE reca_requisitions ADD COLUMN min_qualification        VARCHAR(150);
ALTER TABLE reca_requisitions ADD COLUMN salary_period            VARCHAR(10) NOT NULL DEFAULT 'MONTH' CHECK (salary_period IN ('MONTH', 'YEAR', 'HOUR'));
ALTER TABLE reca_requisitions ADD COLUMN benefits                 TEXT;
ALTER TABLE reca_requisitions ADD COLUMN work_arrangement         VARCHAR(10) CHECK (work_arrangement IS NULL OR work_arrangement IN ('ONSITE', 'HYBRID', 'REMOTE'));
ALTER TABLE reca_requisitions ADD COLUMN province                 VARCHAR(50);
ALTER TABLE reca_requisitions ADD COLUMN contract_months          INTEGER CHECK (contract_months IS NULL OR contract_months > 0);
ALTER TABLE reca_requisitions ADD COLUMN headcount                INTEGER NOT NULL DEFAULT 1 CHECK (headcount >= 1);
ALTER TABLE reca_requisitions ADD COLUMN hiring_contact_id        UUID REFERENCES reca_client_contacts(id);
ALTER TABLE reca_requisitions ADD COLUMN closing_date             DATE;
ALTER TABLE reca_requisitions ADD COLUMN probation_months         INTEGER CHECK (probation_months IS NULL OR (probation_months >= 0 AND probation_months <= 12));
ALTER TABLE reca_requisitions ADD COLUMN reports_to               VARCHAR(150);
ALTER TABLE reca_requisitions ADD COLUMN work_hours               VARCHAR(200);
ALTER TABLE reca_requisitions ADD COLUMN designated_group_preference BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE reca_requisitions ADD COLUMN ee_statement             TEXT;
ALTER TABLE reca_requisitions ADD COLUMN inherent_requirements    TEXT;
ALTER TABLE reca_requisitions ADD COLUMN vetting_checks           TEXT;
ALTER TABLE reca_requisitions ADD COLUMN foreign_nationals_considered BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE reca_requisitions ADD COLUMN wording_confirmed_by     VARCHAR(200);
ALTER TABLE reca_requisitions ADD COLUMN wording_confirmed_at     TIMESTAMPTZ;

-- Private employment agencies must be registered under the Employment Services Act.
ALTER TABLE reca_agency_profiles ADD COLUMN pea_registration_number VARCHAR(60);
