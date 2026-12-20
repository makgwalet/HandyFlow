-- PR-10: commercial lease terms, turnover rent, operating cost recoveries, late fees and interest. Safe to run twice.

ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS late_interest_rate NUMERIC(6,3);   -- percent a year; null = no interest
ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS late_fee            NUMERIC(12,2);  -- flat fee per lease per month with overdue charges; null = no fee

ALTER TABLE leases ADD COLUMN IF NOT EXISTS lease_type       VARCHAR(12) NOT NULL DEFAULT 'RESIDENTIAL';
ALTER TABLE leases ADD COLUMN IF NOT EXISTS opex_share_pct   NUMERIC(6,3);
ALTER TABLE leases ADD COLUMN IF NOT EXISTS turnover_rent_pct NUMERIC(6,3);
ALTER TABLE leases DROP CONSTRAINT IF EXISTS chk_lease_type;
ALTER TABLE leases ADD CONSTRAINT chk_lease_type CHECK (lease_type IN ('RESIDENTIAL','COMMERCIAL'));

-- A monthly operating cost estimate can be a recurring charge.
ALTER TABLE lease_recurring_charges DROP CONSTRAINT IF EXISTS chk_rc_type;
ALTER TABLE lease_recurring_charges ADD CONSTRAINT chk_rc_type CHECK (charge_type IN ('PARKING','UTILITIES','LEVY','OPEX','OTHER'));

CREATE TABLE IF NOT EXISTS property_turnover (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    lease_id     UUID NOT NULL REFERENCES leases(id),
    period_year  INT NOT NULL,
    period_month INT NOT NULL CHECK (period_month BETWEEN 1 AND 12),
    turnover     NUMERIC(16,2) NOT NULL CHECK (turnover >= 0),
    reported_by  UUID,
    reported_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE (lease_id, period_year, period_month)
);
