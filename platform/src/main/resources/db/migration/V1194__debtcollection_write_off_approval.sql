-- Debt Collection: optional second-person approval of write-offs. Off by default: the existing direct write-off keeps working.
ALTER TABLE debtcollection_case_controls ADD COLUMN IF NOT EXISTS require_write_off_approval BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS debtcollection_write_off_requests (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    case_id       UUID NOT NULL,
    status        VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    amount        NUMERIC(15,2) NOT NULL,
    reason        TEXT NOT NULL,
    requested_by  UUID,
    requested_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by    UUID,
    decided_at    TIMESTAMPTZ,
    decision_note TEXT,
    CONSTRAINT chk_dc_write_off_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT chk_dc_write_off_amount CHECK (amount > 0),
    CONSTRAINT chk_dc_write_off_decided CHECK (status = 'PENDING' OR decided_at IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_dc_write_off_case ON debtcollection_write_off_requests (tenant_id, case_id, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_dc_write_off_status ON debtcollection_write_off_requests (tenant_id, status);
-- One open request per case at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_dc_write_off_one_pending ON debtcollection_write_off_requests (tenant_id, case_id) WHERE status = 'PENDING';
