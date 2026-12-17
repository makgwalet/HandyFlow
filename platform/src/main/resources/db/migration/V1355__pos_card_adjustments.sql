-- G7: manual gift-card balance adjustments need a reason and a SECOND person. Re-runnable. The request lives here; the balance only moves, and the
-- append-only card entry (type ADJUST, approved_by set) is only written, when someone else approves.
CREATE TABLE IF NOT EXISTS pos_card_adjustments (
    id                 UUID          NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID          NOT NULL,
    card_id            UUID          NOT NULL REFERENCES pos_cards(id),
    change_amount      NUMERIC(15,2) NOT NULL,
    reason             VARCHAR(200)  NOT NULL,
    status             VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    requested_by       UUID          NOT NULL,
    requested_by_name  VARCHAR(255),
    requested_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    decided_by         UUID,
    decided_by_name    VARCHAR(255),
    decided_at         TIMESTAMPTZ,
    decision_note      VARCHAR(200),
    CONSTRAINT ck_pos_card_adjustments_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_pos_card_adjustments_change CHECK (change_amount <> 0),
    CONSTRAINT ck_pos_card_adjustments_reason CHECK (btrim(reason) <> ''),
    CONSTRAINT ck_pos_card_adjustments_decided CHECK (
        (status = 'PENDING' AND decided_by IS NULL AND decided_at IS NULL) OR
        (status <> 'PENDING' AND decided_by IS NOT NULL AND decided_at IS NOT NULL AND decided_by <> requested_by)),
    CONSTRAINT ck_pos_card_adjustments_reject_note CHECK (status <> 'REJECTED' OR (decision_note IS NOT NULL AND btrim(decision_note) <> ''))
);
CREATE INDEX IF NOT EXISTS ix_pos_card_adjustments_tenant_status ON pos_card_adjustments (tenant_id, status, requested_at);
CREATE INDEX IF NOT EXISTS ix_pos_card_adjustments_card ON pos_card_adjustments (card_id);
