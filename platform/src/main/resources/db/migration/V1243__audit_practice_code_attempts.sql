-- Audit Practice: failed attempts at entering a link code, kept per tenant so guessing is slowed down. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_code_attempts (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    kind         VARCHAR(20) NOT NULL CHECK (kind IN ('FIRM_REDEEM', 'BUSINESS_ACCEPT')),
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_code_attempts ON ap_code_attempts (tenant_id, kind, attempted_at);
