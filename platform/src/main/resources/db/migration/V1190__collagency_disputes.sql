-- Collections Agency: a record of each dispute on a debtor account, and an optional hold while it is open.
-- Raising a dispute already flips the account to DISPUTED; this records who, why, when and how it ended.
-- The hold (no new payment plans while a dispute is open) is off until a tenant switches it on.
CREATE TABLE IF NOT EXISTS collagency_disputes (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    debtor_account_id   UUID NOT NULL,
    raised_date         DATE NOT NULL,
    raised_via          VARCHAR(20) NOT NULL,
    reason              TEXT NOT NULL,
    previous_status     VARCHAR(25) NOT NULL,
    status              VARCHAR(12) NOT NULL DEFAULT 'OPEN',
    outcome             VARCHAR(30),
    resolution_note     TEXT,
    raised_by           UUID,
    resolved_by         UUID,
    resolved_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_collagency_dispute_status CHECK (status IN ('OPEN', 'RESOLVED')),
    CONSTRAINT chk_collagency_dispute_via CHECK (raised_via IN ('DEBTOR', 'CLIENT', 'OTHER')),
    CONSTRAINT chk_collagency_dispute_outcome CHECK (outcome IS NULL OR outcome IN ('DEBT_STANDS', 'RETURNED_TO_CLIENT')),
    CONSTRAINT chk_collagency_dispute_resolved CHECK ((status = 'OPEN' AND outcome IS NULL) OR (status = 'RESOLVED' AND outcome IS NOT NULL AND resolution_note IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_dispute_open ON collagency_disputes (tenant_id, debtor_account_id) WHERE status = 'OPEN';
CREATE INDEX IF NOT EXISTS idx_collagency_disputes_account ON collagency_disputes (tenant_id, debtor_account_id);

CREATE TABLE IF NOT EXISTS collagency_dispute_settings (
    tenant_id     UUID PRIMARY KEY,
    hold_enforced BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
