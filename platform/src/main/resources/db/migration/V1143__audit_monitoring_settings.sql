-- V1143: the company's own settings for continuous monitoring (gap G19, first part).
-- Saved values are used when a scan (including the scheduled one) is not given its own. Without a row the built-in values apply and every rule is on.
-- A switched-off rule is not run, so it raises no new alerts; alerts already raised are kept. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_monitoring_settings (
    tenant_id            UUID PRIMARY KEY,
    threshold            NUMERIC(18, 2) CHECK (threshold IS NULL OR threshold > 0),
    backdated_days       INTEGER CHECK (backdated_days IS NULL OR backdated_days BETWEEN 1 AND 365),
    duplicate_window_days INTEGER CHECK (duplicate_window_days IS NULL OR duplicate_window_days BETWEEN 0 AND 30),
    lookback_days        INTEGER CHECK (lookback_days IS NULL OR lookback_days BETWEEN 1 AND 400),
    disabled_rules       VARCHAR(500) NOT NULL DEFAULT '',
    updated_by           UUID,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);
