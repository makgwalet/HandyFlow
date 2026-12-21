-- Compliance Services CS-08: agreements that renew themselves and raise their fee each year.
-- escalation_percent: added to billing_amount at each renewal (0 = no increase).
-- term_months: length of one renewal term; filled in at the first renewal from the original term.
ALTER TABLE compliance_agreements ADD COLUMN IF NOT EXISTS escalation_percent NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE compliance_agreements ADD COLUMN IF NOT EXISTS term_months INTEGER;
ALTER TABLE compliance_agreements ADD COLUMN IF NOT EXISTS renewals INTEGER NOT NULL DEFAULT 0;
ALTER TABLE compliance_agreements ADD COLUMN IF NOT EXISTS last_renewed_on DATE;

ALTER TABLE compliance_agreements DROP CONSTRAINT IF EXISTS ck_compliance_agreement_escalation;
ALTER TABLE compliance_agreements ADD CONSTRAINT ck_compliance_agreement_escalation CHECK (escalation_percent >= 0 AND escalation_percent <= 100);
ALTER TABLE compliance_agreements DROP CONSTRAINT IF EXISTS ck_compliance_agreement_term_months;
ALTER TABLE compliance_agreements ADD CONSTRAINT ck_compliance_agreement_term_months CHECK (term_months IS NULL OR (term_months >= 1 AND term_months <= 120));

CREATE INDEX IF NOT EXISTS idx_compliance_agreements_active_end ON compliance_agreements (tenant_id, end_date) WHERE status = 'ACTIVE';
