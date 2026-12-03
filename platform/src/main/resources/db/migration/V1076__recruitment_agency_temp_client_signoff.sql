-- Recruitment Agency Phase 7g: the client confirms or disputes a submitted timesheet week through the client portal.
ALTER TABLE reca_timesheets ADD COLUMN client_response VARCHAR(10);
ALTER TABLE reca_timesheets ADD COLUMN client_response_name VARCHAR(200);
ALTER TABLE reca_timesheets ADD COLUMN client_response_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE reca_timesheets ADD COLUMN client_comment VARCHAR(500);
ALTER TABLE reca_timesheets ADD CONSTRAINT chk_reca_timesheets_client_response CHECK (client_response IS NULL OR client_response IN ('CONFIRMED','DISPUTED'));
