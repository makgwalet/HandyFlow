-- POS hardening, phase 1A-8 (audit F-12). Re-runnable. Off by default for every tenant.
ALTER TABLE pos_settings
    ADD COLUMN IF NOT EXISTS enforce_refund_limit BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pos_settings
    ADD COLUMN IF NOT EXISTS max_refund_without_manager NUMERIC(15,2) NOT NULL DEFAULT 0.00;
