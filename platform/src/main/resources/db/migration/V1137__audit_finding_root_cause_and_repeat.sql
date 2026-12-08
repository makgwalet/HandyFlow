-- V1137: root-cause category and repeat-finding link on audit findings (gap G14).
-- root_cause_category: a fixed list so root causes can be counted (the free-text root_cause stays). Empty until someone sets it.
-- repeat_of_finding_id: the earlier finding this one repeats, confirmed by a person (the system only suggests). Existing rows stay empty.
-- Re-runnable.
ALTER TABLE audit_findings ADD COLUMN IF NOT EXISTS root_cause_category VARCHAR(20);
ALTER TABLE audit_findings ADD COLUMN IF NOT EXISTS repeat_of_finding_id UUID REFERENCES audit_findings (id);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_findings_root_cause_category') THEN
        ALTER TABLE audit_findings ADD CONSTRAINT chk_audit_findings_root_cause_category
            CHECK (root_cause_category IS NULL OR root_cause_category IN ('PEOPLE', 'PROCESS', 'SYSTEM', 'POLICY', 'GOVERNANCE', 'EXTERNAL', 'OTHER'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_findings_repeat_not_self') THEN
        ALTER TABLE audit_findings ADD CONSTRAINT chk_audit_findings_repeat_not_self CHECK (repeat_of_finding_id IS NULL OR repeat_of_finding_id <> id);
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_audit_findings_repeat_of ON audit_findings (repeat_of_finding_id) WHERE repeat_of_finding_id IS NOT NULL;
