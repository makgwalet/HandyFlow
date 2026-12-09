-- Audit Practice: the accounts of an engagement and where each belongs in the financial statements, with scope and an optional link to a risk.
-- No balances are held here (those arrive with trial balance snapshots). Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_account_map (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    account_code  VARCHAR(40) NOT NULL,
    account_name  VARCHAR(200) NOT NULL,
    fs_caption    VARCHAR(200) NOT NULL,
    in_scope      BOOLEAN NOT NULL DEFAULT TRUE,
    scope_reason  TEXT,
    risk_id       UUID REFERENCES ap_risks (id) ON DELETE SET NULL,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_map_scope CHECK (in_scope OR (scope_reason IS NOT NULL AND btrim(scope_reason) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_map_code ON ap_account_map (engagement_id, lower(account_code));
CREATE INDEX IF NOT EXISTS ix_ap_map_engagement ON ap_account_map (tenant_id, engagement_id);
