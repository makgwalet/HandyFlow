-- POS-2: safe defaults. (1) A new business must confirm the setup checklist before its first sale.
--        (2) Every settings change is written to a history table.
-- Businesses that already trade are NOT changed: they keep their current settings and count as confirmed.

ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS setup_confirmed_at TIMESTAMPTZ;

-- A business that has sold or opened a shift but never opened the settings screen has no settings row yet.
-- Give it one now (old behaviour: every column default is the old, permissive value), so it does not get the new
-- safe profile by surprise the first time somebody opens the screen.
INSERT INTO pos_settings (id, tenant_id)
SELECT gen_random_uuid(), x.tenant_id
FROM (SELECT tenant_id FROM pos_transactions UNION SELECT tenant_id FROM pos_cash_sessions) x
WHERE NOT EXISTS (SELECT 1 FROM pos_settings s WHERE s.tenant_id = x.tenant_id);

-- Every row that exists today is an existing business: confirmed, settings untouched.
UPDATE pos_settings SET setup_confirmed_at = NOW() WHERE setup_confirmed_at IS NULL;

CREATE TABLE IF NOT EXISTS pos_settings_audit (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    changed_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    changed_by  UUID,
    changed_by_name VARCHAR(200),
    setting     VARCHAR(80)  NOT NULL,
    old_value   VARCHAR(200),
    new_value   VARCHAR(200),
    source      VARCHAR(30)  NOT NULL DEFAULT 'SETTINGS'
);
CREATE INDEX IF NOT EXISTS idx_pos_settings_audit_tenant ON pos_settings_audit (tenant_id, changed_at DESC);
