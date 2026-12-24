-- Clinic: practice-level switch for AI help with lab results. Off by default: with no row, AI is off and nothing leaves the system.
-- A practice turns it on itself (CLINIC_ADMIN); every change is audited. New table only. Safe to run twice.

CREATE TABLE IF NOT EXISTS clinic_ai_settings (
    tenant_id        UUID        PRIMARY KEY,
    lab_ai_enabled   BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_by       UUID,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
