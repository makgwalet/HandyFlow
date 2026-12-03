-- V1097: the audit universe becomes a hierarchy with a type and named owners. All new columns are optional, so existing entries are
-- unchanged: no parent (top level), type PROCESS (what every existing entry was), no owners, no set audit frequency. Re-runnable.

ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS parent_id UUID REFERENCES audit_universe_entries (id);
ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS entity_type VARCHAR(20) NOT NULL DEFAULT 'PROCESS';
ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS business_owner_id UUID;
ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS risk_owner_id UUID;
ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS audit_frequency_months INTEGER;

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_universe_entity_type') THEN
        ALTER TABLE audit_universe_entries ADD CONSTRAINT chk_audit_universe_entity_type CHECK (entity_type IN
            ('ORGANISATION', 'LEGAL_ENTITY', 'DEPARTMENT', 'BRANCH', 'PROCESS', 'SYSTEM', 'PROJECT', 'THIRD_PARTY', 'OTHER'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_universe_frequency') THEN
        ALTER TABLE audit_universe_entries ADD CONSTRAINT chk_audit_universe_frequency CHECK (audit_frequency_months IS NULL OR audit_frequency_months BETWEEN 1 AND 120);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_universe_not_own_parent') THEN
        ALTER TABLE audit_universe_entries ADD CONSTRAINT chk_audit_universe_not_own_parent CHECK (parent_id IS NULL OR parent_id <> id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_audit_universe_parent ON audit_universe_entries (tenant_id, parent_id);
