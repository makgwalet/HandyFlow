-- POS hardening, phase 1A-2 (audit F-01). Re-runnable. Off by default for every tenant.
ALTER TABLE pos_settings
    ADD COLUMN IF NOT EXISTS enforce_price_control BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pos_settings
    ADD COLUMN IF NOT EXISTS max_discount_pct_without_override NUMERIC(5,2) NOT NULL DEFAULT 0.00;
