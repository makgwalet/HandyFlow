-- Debt Collection: watch for old debts that may be time-barred. Off by default; nothing is flagged until switched on.
-- The number of years, whether part payments restart the clock, and the legal source are settings, not code,
-- so counsel can confirm and change them. Interruptions are recorded by staff with a note.
CREATE TABLE IF NOT EXISTS debtcollection_prescription_settings (
    tenant_id           UUID PRIMARY KEY,
    enabled             BOOLEAN NOT NULL DEFAULT FALSE,
    years               SMALLINT NOT NULL DEFAULT 3,
    warn_days           SMALLINT NOT NULL DEFAULT 90,
    payments_interrupt  BOOLEAN NOT NULL DEFAULT FALSE,
    source_note         TEXT,
    verified_by_counsel BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_dc_prescription_years CHECK (years BETWEEN 1 AND 30),
    CONSTRAINT chk_dc_prescription_warn CHECK (warn_days BETWEEN 0 AND 730)
);
CREATE TABLE IF NOT EXISTS debtcollection_prescription_events (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    case_id     UUID NOT NULL,
    event_date  DATE NOT NULL,
    note        TEXT NOT NULL,
    recorded_by UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_dc_prescription_events_case ON debtcollection_prescription_events (tenant_id, case_id);
