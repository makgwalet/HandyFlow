-- V1259: Projects tier limits and enforcement mode, on the generic module tier book (V638), as Collections Agency (V1198) and Bookkeeping (V1173) did.
-- NOTHING is priced or limited here: the audit's proposal (Core free / Starter / Pro / Enterprise) is a commercial decision, so a platform administrator
-- defines tiers and limits through the admin endpoints. Until then, and for any business with no Projects tier, nothing is limited, exactly as today.
-- Enforcement is OFF unless a platform administrator turns it on for a business.

CREATE TABLE IF NOT EXISTS projects_tier_limits (
    module_key       VARCHAR(50) NOT NULL DEFAULT 'projects' CHECK (module_key = 'projects'),
    tier_code        VARCHAR(30) NOT NULL,
    limit_key        VARCHAR(30) NOT NULL CHECK (limit_key IN ('ACTIVE_PROJECTS', 'INTERNAL_USERS')),
    limit_value      INTEGER CHECK (limit_value IS NULL OR limit_value >= 1),
    extra_unit_price NUMERIC(10,2) CHECK (extra_unit_price IS NULL OR extra_unit_price >= 0),
    PRIMARY KEY (tier_code, limit_key),
    FOREIGN KEY (module_key, tier_code) REFERENCES module_tiers (module_key, tier_code)
);

CREATE TABLE IF NOT EXISTS projects_entitlement_settings (
    tenant_id   UUID PRIMARY KEY REFERENCES tenants(id),
    enforcement VARCHAR(10) NOT NULL DEFAULT 'OFF' CHECK (enforcement IN ('OFF', 'MONITOR', 'ENFORCE')),
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
