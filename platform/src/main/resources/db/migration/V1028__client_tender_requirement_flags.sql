-- Mandatory and disqualifying flags on client tender requirements, matching tender_requirements (V1025; decision of 2026-12-01).
-- Existing lines stay mandatory, as the decision says the default is true.
ALTER TABLE client_tender_requirements ADD COLUMN mandatory     BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE client_tender_requirements ADD COLUMN disqualifying BOOLEAN NOT NULL DEFAULT FALSE;
