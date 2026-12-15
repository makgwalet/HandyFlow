-- The number the agency answers for a client (the line customers dial). Lets an agent find the client from the number that rang.
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS answering_number varchar(50);
CREATE INDEX IF NOT EXISTS idx_booka_clients_answering ON booka_agency_clients (tenant_id, answering_number) WHERE answering_number IS NOT NULL;
