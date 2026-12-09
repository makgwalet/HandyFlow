-- Audit Practice: remember which engagement a new one was rolled forward from. Re-runnable.
ALTER TABLE ap_engagements ADD COLUMN IF NOT EXISTS rolled_from_id UUID REFERENCES ap_engagements (id);
-- An engagement is rolled forward at most once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_engagement_rolled_from ON ap_engagements (rolled_from_id) WHERE rolled_from_id IS NOT NULL;
