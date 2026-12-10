-- Internal Audit findings shared with external auditors can be limited to one external audit engagement.
-- NULL (the default, and every existing share) means every auditor of the business, as before. Re-runnable.
ALTER TABLE audit_findings ADD COLUMN IF NOT EXISTS external_engagement_id UUID;
