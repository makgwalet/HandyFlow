-- Settlement offers: an agreed discount on what a debtor owes, approved by a second supervisor. Records authority and tracks payment
-- toward the agreed amount. It does not change the case balance, post anything or write anything off.
CREATE TABLE IF NOT EXISTS debtcollection_settlement_offers (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    case_id            UUID NOT NULL,
    status             VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    outstanding_at_offer NUMERIC(15,2) NOT NULL,
    offered_amount     NUMERIC(15,2) NOT NULL,
    valid_until        DATE NOT NULL,
    reason             TEXT NOT NULL,
    requested_by       UUID,
    requested_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by         UUID,
    decided_at         TIMESTAMPTZ,
    decision_note      TEXT,
    CONSTRAINT chk_dc_settle_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'CLOSED')),
    CONSTRAINT chk_dc_settle_amounts CHECK (offered_amount > 0 AND offered_amount < outstanding_at_offer),
    CONSTRAINT chk_dc_settle_decided CHECK (status = 'PENDING' OR decided_at IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_dc_settle_case ON debtcollection_settlement_offers (tenant_id, case_id, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_dc_settle_status ON debtcollection_settlement_offers (tenant_id, status);
-- One live offer (waiting or approved) per case at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_dc_settle_one_live ON debtcollection_settlement_offers (tenant_id, case_id) WHERE status IN ('PENDING', 'APPROVED');
