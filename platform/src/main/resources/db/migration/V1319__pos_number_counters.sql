-- POS hardening, phase 1A-3 (audit F-02). Re-runnable. One counter row per tenant, created on first use.
CREATE TABLE IF NOT EXISTS pos_number_counters (
    tenant_id   UUID PRIMARY KEY,
    last_value  INTEGER NOT NULL DEFAULT 0
);
