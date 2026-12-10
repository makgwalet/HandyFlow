-- Audit Practice: how an engagement's statement lines are laid out in draft financial statements. Each statement line (the captions used in the account map) is classed as an asset, liability, equity, income or expense and placed under a section heading.
-- The draft statements themselves are worked out from the latest trial balances and are not stored. The firm chooses every heading (none supplied). Re-runnable.
CREATE TABLE IF NOT EXISTS ap_fs_lines (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    caption       VARCHAR(200) NOT NULL CHECK (btrim(caption) <> ''),
    class         VARCHAR(9) NOT NULL CHECK (class IN ('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE')),
    section       VARCHAR(120) NOT NULL CHECK (btrim(section) <> ''),
    sort_order    INT NOT NULL DEFAULT 0 CHECK (sort_order BETWEEN 0 AND 9999),
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_fs_line ON ap_fs_lines (engagement_id, lower(caption));
CREATE INDEX IF NOT EXISTS ix_ap_fs_line_engagement ON ap_fs_lines (tenant_id, engagement_id);
