-- External auditor audit finding F2: a share could not be limited to one engagement.
-- engagement_id empty = shown to every auditor access of the business (exactly as before, so nothing changes for existing
-- shares). engagement_id set = shown only to auditor access that belongs to that engagement. Re-runnable.
ALTER TABLE audit_shares ADD COLUMN IF NOT EXISTS engagement_id UUID REFERENCES external_audit_engagements (id);
CREATE INDEX IF NOT EXISTS idx_audit_shares_engagement ON audit_shares (engagement_id) WHERE engagement_id IS NOT NULL;
