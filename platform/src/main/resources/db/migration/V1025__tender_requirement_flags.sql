-- Mandatory and disqualifying flags on tender requirements (audit D1; decision of 2026-12-01).
-- mandatory: must be satisfied before the package passes validation and before submission. Existing lines stay mandatory, as the decision says the default is true.
-- disqualifying: the bid is ineligible if this is unmet. Kept separate from mandatory on purpose.
ALTER TABLE tender_requirements ADD COLUMN mandatory     BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE tender_requirements ADD COLUMN disqualifying BOOLEAN NOT NULL DEFAULT FALSE;
