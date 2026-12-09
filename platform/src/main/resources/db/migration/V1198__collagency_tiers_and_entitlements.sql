-- V1198: Collections Agency tier limits and enforcement mode, on the generic module tier book (V638), as Bookkeeping (V1173) and Internal Audit did.
-- NOTHING is proposed here: the plan figures for this module are not in the project, so no tier, price or limit is seeded. A platform administrator defines the
-- tiers and limits (see the admin endpoints) once they are decided. Until then, and for any business with no tier, nothing is limited, exactly as today.
-- Enforcement is OFF unless a platform administrator turns it on for a business.

CREATE TABLE IF NOT EXISTS collagency_tier_limits (
    module_key       VARCHAR(50) NOT NULL DEFAULT 'collectionsagency' CHECK (module_key = 'collectionsagency'),
    tier_code        VARCHAR(30) NOT NULL,
    limit_key        VARCHAR(30) NOT NULL CHECK (limit_key IN ('CREDITOR_CLIENTS', 'COLLECTORS', 'ACTIVE_ACCOUNTS')),
    limit_value      INTEGER CHECK (limit_value IS NULL OR limit_value >= 1),
    extra_unit_price NUMERIC(10,2) CHECK (extra_unit_price IS NULL OR extra_unit_price >= 0),
    PRIMARY KEY (tier_code, limit_key),
    FOREIGN KEY (module_key, tier_code) REFERENCES module_tiers (module_key, tier_code)
);

CREATE TABLE IF NOT EXISTS collagency_entitlement_settings (
    tenant_id   UUID PRIMARY KEY REFERENCES tenants(id),
    enforcement VARCHAR(10) NOT NULL DEFAULT 'OFF' CHECK (enforcement IN ('OFF', 'MONITOR', 'ENFORCE')),
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
