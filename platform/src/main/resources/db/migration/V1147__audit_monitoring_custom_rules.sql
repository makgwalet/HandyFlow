-- V1147: monitoring rules written by the company (gap G19).
-- A rule is a few plain conditions over journals or bank payments (amount range, words in the description or reference, posted at a weekend, manual journals only).
-- It never runs code. Matches are filed as alerts for a person to look at, like the built-in rules. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_monitoring_custom_rules (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID           NOT NULL,
    name          VARCHAR(80)    NOT NULL,
    source        VARCHAR(12)    NOT NULL CHECK (source IN ('JOURNAL', 'BANK_PAYMENT')),
    min_amount    NUMERIC(15, 2) CHECK (min_amount IS NULL OR min_amount > 0),
    max_amount    NUMERIC(15, 2) CHECK (max_amount IS NULL OR max_amount > 0),
    text_contains VARCHAR(100),
    weekend_only  BOOLEAN        NOT NULL DEFAULT FALSE,
    manual_only   BOOLEAN        NOT NULL DEFAULT FALSE,
    severity      VARCHAR(6)     NOT NULL CHECK (severity IN ('HIGH', 'MEDIUM', 'LOW')),
    enabled       BOOLEAN        NOT NULL DEFAULT TRUE,
    created_by    UUID,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT chk_audit_custom_rule_condition CHECK (min_amount IS NOT NULL OR max_amount IS NOT NULL OR text_contains IS NOT NULL OR weekend_only),
    CONSTRAINT chk_audit_custom_rule_range CHECK (min_amount IS NULL OR max_amount IS NULL OR min_amount <= max_amount),
    CONSTRAINT chk_audit_custom_rule_manual CHECK (NOT manual_only OR source = 'JOURNAL')
);
CREATE INDEX IF NOT EXISTS idx_audit_custom_rules_tenant ON audit_monitoring_custom_rules (tenant_id);
