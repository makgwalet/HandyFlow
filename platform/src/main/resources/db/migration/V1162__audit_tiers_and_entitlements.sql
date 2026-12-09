-- V1162: Internal Audit tiers and entitlements (G17, second part). Built on the generic module tier book (V638) and the way Warehousing does limits (V629 to V634).
-- PROPOSED launch prices and limits from the 8 December decision; nothing is approved, nothing is enforced, and a business with no tier is unlimited, as today.
-- Platform subscription (the tier), module subscription (tenant_module_subscriptions), feature entitlements, usage meters and add-ons stay separate.

INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES
    ('internal-audit', 'SOLO',         'Solo',         10),
    ('internal-audit', 'TEAM',         'Team',         20),
    ('internal-audit', 'PROFESSIONAL', 'Professional', 30),
    ('internal-audit', 'BUSINESS',     'Business',     40),
    ('internal-audit', 'ENTERPRISE',   'Enterprise',   50)
ON CONFLICT (module_key, tier_code) DO NOTHING;

-- Proposed prices, monthly, excluding VAT. approved = false, so nothing bills from them until an administrator approves each. Enterprise is negotiated (no amount).
INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, effective_from, note) VALUES
    ('internal-audit', 'SOLO',         'MONTHLY',  799.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (8 Dec decision). Not approved.'),
    ('internal-audit', 'TEAM',         'MONTHLY', 1799.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (8 Dec decision). Not approved.'),
    ('internal-audit', 'PROFESSIONAL', 'MONTHLY', 3999.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (8 Dec decision). Recommended core tier. Not approved.'),
    ('internal-audit', 'BUSINESS',     'MONTHLY', 7999.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (8 Dec decision). Not approved.'),
    ('internal-audit', 'ENTERPRISE',   'MONTHLY',    NULL, DATE '2026-12-09', 'Negotiated per business.')
ON CONFLICT (module_key, tier_code, billing_period, effective_from) DO NOTHING;

-- What each tier allows. NULL = no limit. Every tier keeps audit integrity: no limit here ever hides or deletes evidence, findings, reports or the audit trail.
-- STORAGE_MB is left unset (NULL) for every tier because the decision gave no storage figures; set them with an UPDATE once agreed.
CREATE TABLE IF NOT EXISTS audit_tier_limits (
    module_key  VARCHAR(50) NOT NULL DEFAULT 'internal-audit' CHECK (module_key = 'internal-audit'),
    tier_code   VARCHAR(30) NOT NULL,
    limit_key   VARCHAR(30) NOT NULL CHECK (limit_key IN ('USERS', 'LEGAL_ENTITIES', 'ACTIVE_ENGAGEMENTS', 'STORAGE_MB')),
    limit_value INTEGER CHECK (limit_value IS NULL OR limit_value >= 1),
    proposed    BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (tier_code, limit_key),
    FOREIGN KEY (module_key, tier_code) REFERENCES module_tiers (module_key, tier_code)
);

INSERT INTO audit_tier_limits (tier_code, limit_key, limit_value) VALUES
    ('SOLO',         'USERS',              2), ('SOLO',         'LEGAL_ENTITIES',   3), ('SOLO',         'ACTIVE_ENGAGEMENTS',   5), ('SOLO',         'STORAGE_MB', NULL),
    ('TEAM',         'USERS',              5), ('TEAM',         'LEGAL_ENTITIES',  10), ('TEAM',         'ACTIVE_ENGAGEMENTS',  15), ('TEAM',         'STORAGE_MB', NULL),
    ('PROFESSIONAL', 'USERS',             15), ('PROFESSIONAL', 'LEGAL_ENTITIES',  30), ('PROFESSIONAL', 'ACTIVE_ENGAGEMENTS',  50), ('PROFESSIONAL', 'STORAGE_MB', NULL),
    ('BUSINESS',     'USERS',             30), ('BUSINESS',     'LEGAL_ENTITIES', 100), ('BUSINESS',     'ACTIVE_ENGAGEMENTS', 150), ('BUSINESS',     'STORAGE_MB', NULL),
    ('ENTERPRISE',   'USERS',           NULL), ('ENTERPRISE',   'LEGAL_ENTITIES', NULL), ('ENTERPRISE',   'ACTIVE_ENGAGEMENTS', NULL), ('ENTERPRISE',   'STORAGE_MB', NULL)
ON CONFLICT (tier_code, limit_key) DO NOTHING;

-- How a business's tier is applied. OFF (the default, and what a missing row means) = recorded only; MONITOR = usage measured and warned on, nothing refused;
-- ENFORCE = new things are refused at a limit. Set by a platform administrator. Even ENFORCE never blocks reading existing evidence, findings, reports or the audit
-- trail, and never archives or deletes anything.
CREATE TABLE IF NOT EXISTS audit_entitlement_settings (
    tenant_id   UUID PRIMARY KEY REFERENCES tenants(id),
    enforcement VARCHAR(10) NOT NULL DEFAULT 'OFF' CHECK (enforcement IN ('OFF', 'MONITOR', 'ENFORCE')),
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
