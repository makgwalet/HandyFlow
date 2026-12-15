-- POS hardening, phase 1A-5 (audit F-05, F-09). Re-runnable. Off by default for every tenant.
ALTER TABLE pos_settings
    ADD COLUMN IF NOT EXISTS accurate_cash_up BOOLEAN NOT NULL DEFAULT FALSE;
