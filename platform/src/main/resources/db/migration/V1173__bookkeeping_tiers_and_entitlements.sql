-- V1173: Bookkeeping tiers and entitlements (plan decision D4), on the generic module tier book (V638), as Internal Audit did in V1162.
-- PROPOSED launch prices and limits from the Bookkeeping plan; nothing is approved, nothing is enforced, and a business with no tier is unlimited, as today.
-- Only two things are counted: active client files and people with Bookkeeping access. Only client files can ever be refused (see BkEntitlementService).

INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES
    ('bookkeeping', 'SOLO',       'Solo',       10),
    ('bookkeeping', 'STARTER',    'Starter',    20),
    ('bookkeeping', 'GROWTH',     'Growth',     30),
    ('bookkeeping', 'BUSINESS',   'Business',   40),
    ('bookkeeping', 'ENTERPRISE', 'Enterprise', 50)
ON CONFLICT (module_key, tier_code) DO NOTHING;

-- Proposed prices, monthly, excluding VAT. approved = false, so nothing bills from them until an administrator approves each. Enterprise is negotiated.
INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, effective_from, note) VALUES
    ('bookkeeping', 'SOLO',       'MONTHLY',  349.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (Bookkeeping plan). Not verified against the market. Not approved.'),
    ('bookkeeping', 'STARTER',    'MONTHLY',  799.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (Bookkeeping plan). Not approved.'),
    ('bookkeeping', 'GROWTH',     'MONTHLY', 1699.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (Bookkeeping plan). Recommended target tier. Not approved.'),
    ('bookkeeping', 'BUSINESS',   'MONTHLY', 3499.00, DATE '2026-12-09', 'Proposed launch price, excl. VAT (Bookkeeping plan). Not approved.'),
    ('bookkeeping', 'ENTERPRISE', 'MONTHLY',    NULL, DATE '2026-12-09', 'Negotiated per business.')
ON CONFLICT (module_key, tier_code, billing_period, effective_from) DO NOTHING;

-- What each tier allows. NULL = no limit. Client portal users are never counted; closed-period protection and audit history are in every tier.
CREATE TABLE IF NOT EXISTS bk_tier_limits (
    module_key  VARCHAR(50) NOT NULL DEFAULT 'bookkeeping' CHECK (module_key = 'bookkeeping'),
    tier_code   VARCHAR(30) NOT NULL,
    limit_key   VARCHAR(30) NOT NULL CHECK (limit_key IN ('CLIENT_FILES', 'USERS')),
    limit_value INTEGER CHECK (limit_value IS NULL OR limit_value >= 1),
    proposed    BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (tier_code, limit_key),
    FOREIGN KEY (module_key, tier_code) REFERENCES module_tiers (module_key, tier_code)
);

INSERT INTO bk_tier_limits (tier_code, limit_key, limit_value) VALUES
    ('SOLO',       'CLIENT_FILES',   5), ('SOLO',       'USERS',    1),
    ('STARTER',    'CLIENT_FILES',  20), ('STARTER',    'USERS',    3),
    ('GROWTH',     'CLIENT_FILES',  60), ('GROWTH',     'USERS',    8),
    ('BUSINESS',   'CLIENT_FILES', 200), ('BUSINESS',   'USERS',   20),
    ('ENTERPRISE', 'CLIENT_FILES', NULL), ('ENTERPRISE', 'USERS', NULL)
ON CONFLICT (tier_code, limit_key) DO NOTHING;

-- How a business's tier is applied. OFF (the default, and what a missing row means) = shown only; MONITOR = overshoot noted in the audit trail, nothing refused;
-- ENFORCE = a new or reactivated client file is refused at the limit. Set by a platform administrator. Nothing existing is ever hidden, archived or deleted.
CREATE TABLE IF NOT EXISTS bk_entitlement_settings (
    tenant_id   UUID PRIMARY KEY REFERENCES tenants(id),
    enforcement VARCHAR(10) NOT NULL DEFAULT 'OFF' CHECK (enforcement IN ('OFF', 'MONITOR', 'ENFORCE')),
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
