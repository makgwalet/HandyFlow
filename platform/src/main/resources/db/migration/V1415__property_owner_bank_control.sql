-- Owner bank detail changes need a second person, then a cooling-off before the next payout (PR-26).
-- Bank details that are already on file stay as they are. Only new entries and changes go through approval.
ALTER TABLE property_owners ADD COLUMN IF NOT EXISTS payout_hold_until TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS property_owner_bank_changes (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    owner_id        UUID         NOT NULL REFERENCES property_owners(id),
    bank_name       VARCHAR(80),
    branch_code     VARCHAR(10),
    account_number  TEXT,                     -- encrypted; empty means "keep the account number on file"
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    requested_by    UUID,
    requested_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_note   VARCHAR(300)
);
-- One waiting change per owner.
CREATE UNIQUE INDEX IF NOT EXISTS uq_owner_bank_pending ON property_owner_bank_changes (owner_id) WHERE status = 'PENDING';
