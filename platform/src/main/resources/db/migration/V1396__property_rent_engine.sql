-- Property PR-2: rent engine and lease ledger.
-- Every money event on a lease (charge, receipt, credit, reversal) is a row in lease_transactions. Receipts are matched to charges in
-- lease_allocations. lease_payments stays as the per-month rent view the screens and the portal read; each rent charge is linked to its row.

ALTER TABLE leases ADD COLUMN IF NOT EXISTS vat_treatment VARCHAR(10) NOT NULL DEFAULT 'EXEMPT';
ALTER TABLE leases ADD COLUMN IF NOT EXISTS cpa_applies   BOOLEAN     NOT NULL DEFAULT TRUE;
ALTER TABLE leases DROP CONSTRAINT IF EXISTS chk_lease_vat;
ALTER TABLE leases ADD CONSTRAINT chk_lease_vat CHECK (vat_treatment IN ('EXEMPT','STANDARD'));

-- Letting a dwelling is VAT-exempt; commercial letting by a vendor is standard-rated (R-VAT-01/02). Staff can change it per lease.
UPDATE leases l SET vat_treatment = 'STANDARD'
  FROM property_units u JOIN properties p ON p.id = u.property_id
 WHERE u.id = l.unit_id AND upper(p.property_type) = 'COMMERCIAL';
-- CPA s14 does not apply between companies; the lessee id number is the only hint we have, so leave it on and let staff switch it off.

CREATE TABLE IF NOT EXISTS property_settings (
    tenant_id             UUID PRIMARY KEY,
    grace_days            INTEGER      NOT NULL DEFAULT 0,
    ar_account_code       VARCHAR(20)  NOT NULL DEFAULT '1100',
    rent_account_code     VARCHAR(20)  NOT NULL DEFAULT '4000',
    other_income_code     VARCHAR(20)  NOT NULL DEFAULT '4000',
    vat_account_code      VARCHAR(20)  NOT NULL DEFAULT '2100',
    deposit_account_code  VARCHAR(20)  NOT NULL DEFAULT '2500',
    deposit_interest_code VARCHAR(20)  NOT NULL DEFAULT '5900',
    auto_billing          BOOLEAN      NOT NULL DEFAULT FALSE,   -- the nightly job runs the billing run on the 1st when this is on
    updated_at            TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_prop_grace CHECK (grace_days BETWEEN 0 AND 60)
);

CREATE TABLE IF NOT EXISTS lease_terms (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID          NOT NULL,
    lease_id       UUID          NOT NULL REFERENCES leases(id),
    effective_from DATE          NOT NULL,
    monthly_rent   NUMERIC(15,2) NOT NULL,
    reason         VARCHAR(20)   NOT NULL DEFAULT 'OPENING',   -- OPENING, ESCALATION, MANUAL, RENEWAL
    created_at     TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT uq_lease_term UNIQUE (lease_id, effective_from)
);
CREATE INDEX IF NOT EXISTS ix_lease_terms_lease ON lease_terms (lease_id, effective_from);

INSERT INTO lease_terms (tenant_id, lease_id, effective_from, monthly_rent, reason)
SELECT tenant_id, id, start_date, monthly_rent, 'OPENING' FROM leases
ON CONFLICT (lease_id, effective_from) DO NOTHING;

CREATE TABLE IF NOT EXISTS lease_recurring_charges (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL,
    lease_id      UUID          NOT NULL REFERENCES leases(id),
    charge_type   VARCHAR(20)   NOT NULL,
    description   VARCHAR(200)  NOT NULL,
    amount        NUMERIC(15,2) NOT NULL,                       -- excluding VAT
    vat_treatment VARCHAR(10),                                  -- null = follow the lease
    start_date    DATE          NOT NULL,
    end_date      DATE,
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_rc_amount CHECK (amount > 0),
    CONSTRAINT chk_rc_type CHECK (charge_type IN ('PARKING','UTILITIES','LEVY','OTHER'))
);
CREATE INDEX IF NOT EXISTS ix_rc_lease ON lease_recurring_charges (lease_id);

CREATE TABLE IF NOT EXISTS billing_runs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL,
    period_year   INTEGER       NOT NULL,
    period_month  INTEGER       NOT NULL,
    status        VARCHAR(12)   NOT NULL DEFAULT 'COMPLETE',    -- COMPLETE or PARTIAL (some leases failed)
    leases_seen   INTEGER       NOT NULL DEFAULT 0,
    charges_made  INTEGER       NOT NULL DEFAULT 0,
    skipped       INTEGER       NOT NULL DEFAULT 0,
    failed        INTEGER       NOT NULL DEFAULT 0,
    total_amount  NUMERIC(15,2) NOT NULL DEFAULT 0,
    failures      TEXT,
    started_at    TIMESTAMP     NOT NULL DEFAULT now(),
    finished_at   TIMESTAMP,
    created_by    UUID
);
CREATE INDEX IF NOT EXISTS ix_billing_runs_tenant ON billing_runs (tenant_id, period_year DESC, period_month DESC);

CREATE TABLE IF NOT EXISTS lease_transactions (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID          NOT NULL,
    lease_id       UUID          NOT NULL REFERENCES leases(id),
    tx_type        VARCHAR(10)   NOT NULL,                      -- CHARGE, RECEIPT, CREDIT, REVERSAL
    charge_type    VARCHAR(20),                                 -- RENT, DEPOSIT, PARKING, UTILITIES, LEVY, LATE_FEE, INTEREST, OTHER (charges and credits)
    period_year    INTEGER,
    period_month   INTEGER,
    tx_date        DATE          NOT NULL,
    due_date       DATE,
    amount_excl    NUMERIC(15,2) NOT NULL,
    vat_amount     NUMERIC(15,2) NOT NULL DEFAULT 0,
    amount         NUMERIC(15,2) NOT NULL,                      -- gross, always positive
    description    VARCHAR(300),
    reference      VARCHAR(100),
    method         VARCHAR(30),
    bank_account_id UUID,
    reverses_id    UUID REFERENCES lease_transactions(id),
    reversed       BOOLEAN       NOT NULL DEFAULT FALSE,
    reason         VARCHAR(300),
    invoice_number VARCHAR(40),
    billing_run_id UUID,
    created_at     TIMESTAMP     NOT NULL DEFAULT now(),
    created_by     UUID,
    version        BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_ltx_type CHECK (tx_type IN ('CHARGE','RECEIPT','CREDIT','REVERSAL')),
    CONSTRAINT chk_ltx_amount CHECK (amount > 0 AND vat_amount >= 0 AND amount_excl >= 0)
);
-- One live charge per lease, type, description and month: a billing run can be repeated safely (R-BIL-02).
CREATE UNIQUE INDEX IF NOT EXISTS uq_ltx_charge_period
    ON lease_transactions (lease_id, charge_type, description, period_year, period_month)
 WHERE tx_type = 'CHARGE' AND reversed = FALSE AND period_year IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_ltx_lease ON lease_transactions (lease_id, tx_date);
CREATE INDEX IF NOT EXISTS ix_ltx_tenant_date ON lease_transactions (tenant_id, tx_date);

CREATE TABLE IF NOT EXISTS lease_allocations (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL,
    lease_id    UUID          NOT NULL,
    receipt_id  UUID          NOT NULL REFERENCES lease_transactions(id),
    charge_id   UUID          NOT NULL REFERENCES lease_transactions(id),
    amount      NUMERIC(15,2) NOT NULL,
    reversed    BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_alloc_amount CHECK (amount > 0)
);
CREATE INDEX IF NOT EXISTS ix_alloc_charge ON lease_allocations (charge_id) WHERE reversed = FALSE;
CREATE INDEX IF NOT EXISTS ix_alloc_receipt ON lease_allocations (receipt_id) WHERE reversed = FALSE;

ALTER TABLE lease_payments ADD COLUMN IF NOT EXISTS charge_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uq_lease_payments_charge ON lease_payments (charge_id) WHERE charge_id IS NOT NULL;

-- Bring the existing rent rows into the ledger once: a rent charge for the amount due and a receipt for what was paid, allocated to it.
-- WAIVED rows get a charge and an equal credit so the lease balance is zero.
DO $$
DECLARE r RECORD; cid UUID; rid UUID;
BEGIN
  FOR r IN SELECT * FROM lease_payments WHERE charge_id IS NULL AND amount_due > 0 ORDER BY lease_id, period_year, period_month LOOP
    cid := gen_random_uuid();
    INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, period_year, period_month, tx_date, due_date,
                                    amount_excl, vat_amount, amount, description, reference, created_at)
    VALUES (cid, r.tenant_id, r.lease_id, 'CHARGE', 'RENT', r.period_year, r.period_month, r.due_date, r.due_date,
            r.amount_due, 0, r.amount_due, 'Rent ' || r.period_year || '-' || lpad(r.period_month::text, 2, '0'), 'RENT-' || r.period_year || lpad(r.period_month::text, 2, '0'), r.created_at);
    UPDATE lease_payments SET charge_id = cid WHERE id = r.id;
    IF r.amount_paid > 0 THEN
      rid := gen_random_uuid();
      INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, tx_date, amount_excl, vat_amount, amount, description, reference, method, created_at)
      VALUES (rid, r.tenant_id, r.lease_id, 'RECEIPT', COALESCE(r.paid_date, r.due_date), r.amount_paid, 0, r.amount_paid,
              'Payment received', r.reference, r.payment_method, r.updated_at);
      INSERT INTO lease_allocations (tenant_id, lease_id, receipt_id, charge_id, amount) VALUES (r.tenant_id, r.lease_id, rid, cid, r.amount_paid);
    ELSIF r.status = 'WAIVED' THEN
      rid := gen_random_uuid();
      INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, period_year, period_month, tx_date, amount_excl, vat_amount, amount, description, reason, created_at)
      VALUES (rid, r.tenant_id, r.lease_id, 'CREDIT', 'RENT', r.period_year, r.period_month, r.due_date, r.amount_due, 0, r.amount_due, 'Rent waived', 'Waived before the ledger existed', r.updated_at);
      INSERT INTO lease_allocations (tenant_id, lease_id, receipt_id, charge_id, amount) VALUES (r.tenant_id, r.lease_id, rid, cid, r.amount_due);
    END IF;
  END LOOP;
END $$;
