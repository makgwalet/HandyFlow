-- V1159: a workpaper file and a finding can say which legal entity (and business unit) they are about (G9, fourth part). Additive; nothing is filled in.
-- The server only accepts an entity that is inside the engagement's scope list (V1157), and refuses to take an entity out of an engagement's scope while work is still tagged with it.
ALTER TABLE audit_workpaper_files ADD COLUMN IF NOT EXISTS legal_entity_id UUID REFERENCES legal_entities(id);
ALTER TABLE audit_workpaper_files ADD COLUMN IF NOT EXISTS business_unit_id UUID REFERENCES business_units(id);
ALTER TABLE audit_findings ADD COLUMN IF NOT EXISTS legal_entity_id UUID REFERENCES legal_entities(id);
ALTER TABLE audit_findings ADD COLUMN IF NOT EXISTS business_unit_id UUID REFERENCES business_units(id);
CREATE INDEX IF NOT EXISTS ix_audit_workpaper_files_entity ON audit_workpaper_files (tenant_id, legal_entity_id) WHERE legal_entity_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_audit_findings_entity ON audit_findings (tenant_id, legal_entity_id) WHERE legal_entity_id IS NOT NULL;
