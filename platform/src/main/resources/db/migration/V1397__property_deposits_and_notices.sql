-- Property PR-3: deposit register (interest, deductions, settlement) and statutory notices.
-- Deposit money comes in as receipts matched to a DEPOSIT charge in the lease ledger (V1396), so it posts to a deposit liability account.

ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS deposit_bank_account_id UUID;   -- the designated interest-bearing account (R-DEP-02)

CREATE TABLE IF NOT EXISTS deposit_rates (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID          NOT NULL,
    effective_from DATE          NOT NULL,
    annual_percent NUMERIC(6,3)  NOT NULL,
    note           VARCHAR(200),
    created_at     TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT uq_deposit_rate UNIQUE (tenant_id, effective_from),
    CONSTRAINT chk_deposit_rate CHECK (annual_percent >= 0 AND annual_percent <= 50)
);

-- Costs the landlord proposes to take from the deposit. Each needs a reason and where the evidence is (R-DEP-06).
CREATE TABLE IF NOT EXISTS deposit_deductions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL,
    lease_id    UUID          NOT NULL REFERENCES leases(id),
    item        VARCHAR(200)  NOT NULL,
    reason      VARCHAR(500)  NOT NULL,
    evidence    VARCHAR(500)  NOT NULL,
    amount      NUMERIC(15,2) NOT NULL,
    created_by  UUID,
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_deduction_amount CHECK (amount > 0)
);
CREATE INDEX IF NOT EXISTS ix_deposit_deductions_lease ON deposit_deductions (lease_id);

CREATE TABLE IF NOT EXISTS deposit_settlements (
    lease_id          UUID PRIMARY KEY REFERENCES leases(id),
    tenant_id         UUID          NOT NULL,
    settled_on        DATE          NOT NULL,
    outgoing_attended BOOLEAN       NOT NULL,
    restored_on       DATE,
    refund_due        DATE          NOT NULL,
    held              NUMERIC(15,2) NOT NULL,
    interest          NUMERIC(15,2) NOT NULL,
    deductions        NUMERIC(15,2) NOT NULL,
    applied           NUMERIC(15,2) NOT NULL,
    shortfall         NUMERIC(15,2) NOT NULL,
    refunded          NUMERIC(15,2) NOT NULL,
    bank_account_id   UUID,
    created_by        UUID,
    created_at        TIMESTAMP     NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS lease_notices (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    lease_id       UUID         NOT NULL REFERENCES leases(id),
    notice_type    VARCHAR(24)  NOT NULL,       -- CPA_EXPIRY, TENANT_CANCELLATION, BREACH
    notice_number  VARCHAR(30),
    given_on       DATE         NOT NULL,
    channel        VARCHAR(20)  NOT NULL DEFAULT 'EMAIL',
    term_end       DATE,                        -- the end date the notice is about
    window_from    DATE,
    window_to      DATE,
    timing         VARCHAR(12),                 -- IN_WINDOW, TOO_EARLY, TOO_LATE
    effective_date DATE,                        -- cancellation date, or the day the time to remedy runs out
    proposed_rent  NUMERIC(15,2),
    details        VARCHAR(1000),
    status         VARCHAR(12)  NOT NULL DEFAULT 'GIVEN',   -- GIVEN, VOID
    created_by     UUID,
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_notice_type CHECK (notice_type IN ('CPA_EXPIRY','TENANT_CANCELLATION','BREACH'))
);
-- One expiry notice per term (R-CPA-03).
CREATE UNIQUE INDEX IF NOT EXISTS uq_notice_expiry_term ON lease_notices (lease_id, term_end) WHERE notice_type = 'CPA_EXPIRY' AND status = 'GIVEN';
CREATE INDEX IF NOT EXISTS ix_notices_lease ON lease_notices (lease_id, given_on);

-- Existing leases with a deposit get a DEPOSIT charge in the ledger; if the old "deposit paid" flag was on, a receipt as well.
-- (History is not posted to the general ledger. Only new transactions post.)
DO $$
DECLARE r RECORD; cid UUID; rid UUID;
BEGIN
  FOR r IN SELECT l.* FROM leases l WHERE l.deposit_amount > 0 AND l.deleted_at IS NULL
           AND NOT EXISTS (SELECT 1 FROM lease_transactions t WHERE t.lease_id = l.id AND t.charge_type = 'DEPOSIT') LOOP
    cid := gen_random_uuid();
    INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, tx_date, due_date, amount_excl, vat_amount, amount, description, reference)
    VALUES (cid, r.tenant_id, r.id, 'CHARGE', 'DEPOSIT', r.start_date, r.start_date, r.deposit_amount, 0, r.deposit_amount, 'Deposit', 'DEPOSIT');
    IF r.deposit_paid THEN
      rid := gen_random_uuid();
      INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, tx_date, amount_excl, vat_amount, amount, description, method)
      VALUES (rid, r.tenant_id, r.id, 'RECEIPT', r.start_date, r.deposit_amount, 0, r.deposit_amount, 'Deposit received', 'EFT');
      INSERT INTO lease_allocations (tenant_id, lease_id, receipt_id, charge_id, amount) VALUES (r.tenant_id, r.id, rid, cid, r.deposit_amount);
    END IF;
  END LOOP;
END $$;
