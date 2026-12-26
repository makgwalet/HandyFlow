-- The billing engine: one set of tables for what HandyFlow charges a company (findings C4, C5, C6, H4, H6, M8).
--
-- Adds before it removes: admin_tenant_invoices is copied into billing_invoices and then only kept to read. Nothing is deleted.
-- No price here is charged. The platform prices of the pricing proposal are added as proposals; the engine uses a price only after an
-- administrator approves it (POST /api/v1/admin/pricing/prices/{id}/approve).
--
-- ROLLBACK (the previous version writes to admin_tenant_invoices again; invoices made after this migration are not in it, so export them first):
--   DROP TRIGGER trg_admin_tenant_invoices_read_only ON admin_tenant_invoices;
--   DROP FUNCTION admin_tenant_invoices_read_only();
--   DROP VIEW billing_monthly_revenue;
--   DROP TABLE billing_changes, billing_quotes, billing_unbilled_periods, billing_meter_readings, billing_payments, billing_credit_notes, billing_invoice_lines, billing_invoices, subscription_events;
--   DROP FUNCTION subscription_events_append_only();
--   DROP SEQUENCE billing_credit_note_seq;
--   DELETE FROM module_tier_prices WHERE module_key IN ('platform', 'platform-seat', 'platform-worker');
--   DELETE FROM tenant_module_subscriptions WHERE module_key IN ('platform', 'platform-seat', 'platform-worker');
--   DELETE FROM module_tiers WHERE module_key IN ('platform', 'platform-seat', 'platform-worker');
--   ALTER TABLE module_tier_prices DROP COLUMN unit_name, DROP COLUMN unit_amount, DROP COLUMN units_included;
--   ALTER TABLE tenant_module_subscriptions DROP COLUMN unit_name, DROP COLUMN unit_amount, DROP COLUMN units_included, DROP COLUMN quantity;
--   DELETE FROM admin_users WHERE id = '00000000-0000-0000-0000-000000000001' AND NOT EXISTS (SELECT 1 FROM admin_audit_log WHERE admin_user_id = '00000000-0000-0000-0000-000000000001');
--   DELETE FROM flyway_schema_history WHERE version = '1524';

-- ── The system actor (C5) ────────────────────────────────────────────────────────────────────────────────────────────
-- Scheduled billing signs its work as this row. It can never sign in: it is not active and '!' is not a password hash.
INSERT INTO admin_users (id, email, password_hash, full_name, role, active)
VALUES ('00000000-0000-0000-0000-000000000001', 'billing-scheduler@handyflow.co.za', '!', 'HandyFlow billing (automatic)', 'READ_ONLY', FALSE)
ON CONFLICT DO NOTHING;

-- ── Price book: a base price plus a price per unit above an included number ──────────────────────────────────────────
ALTER TABLE module_tier_prices
    ADD COLUMN unit_name      VARCHAR(40),
    ADD COLUMN unit_amount    NUMERIC(12,2) CHECK (unit_amount >= 0),
    ADD COLUMN units_included INTEGER CHECK (units_included >= 0);
ALTER TABLE tenant_module_subscriptions
    ADD COLUMN unit_name      VARCHAR(40),
    ADD COLUMN unit_amount    NUMERIC(12,2) CHECK (unit_amount >= 0),
    ADD COLUMN units_included INTEGER CHECK (units_included >= 0),
    ADD COLUMN quantity       INTEGER CHECK (quantity >= 0);

-- 'platform' is the tier itself, 'platform-seat' and 'platform-worker' the price of one more. Included seats come from usage_limits (SEATS), so
-- the approved number stays in one place.
INSERT INTO module_tiers (module_key, tier_code, name, sort_order)
SELECT k, c, n, s FROM (VALUES ('platform'), ('platform-seat'), ('platform-worker')) m(k),
       (VALUES ('STARTER', 'Starter', 10), ('GROWTH', 'Growth', 20), ('BUSINESS', 'Business', 30), ('ENTERPRISE', 'Enterprise', 40)) t(c, n, s)
ON CONFLICT (module_key, tier_code) DO NOTHING;

INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, unit_name, unit_amount, units_included, effective_from, note)
VALUES ('platform', 'STARTER',    'MONTHLY',     0, NULL, NULL, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: R0 with a paid module'),
       ('platform', 'GROWTH',     'MONTHLY',  1299, NULL, NULL, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform', 'BUSINESS',   'MONTHLY',  2999, NULL, NULL, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform', 'ENTERPRISE', 'MONTHLY',  NULL, NULL, NULL, NULL, DATE '2027-01-01', 'Agreed per company, from R9,500'),
       ('platform', 'GROWTH',     'ANNUAL',  12990, NULL, NULL, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: two months free'),
       ('platform', 'BUSINESS',   'ANNUAL',  29990, NULL, NULL, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: two months free'),
       ('platform-seat', 'STARTER',    'MONTHLY', 0, 'seat', 129, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: up to 10 seats'),
       ('platform-seat', 'GROWTH',     'MONTHLY', 0, 'seat',  59, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: up to 35 seats'),
       ('platform-seat', 'BUSINESS',   'MONTHLY', 0, 'seat',  49, NULL, DATE '2027-01-01', 'Proposal of 26 Dec 2026: up to 150 seats'),
       ('platform-seat', 'ENTERPRISE', 'MONTHLY', 0, 'seat',  45, 100,  DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform-worker', 'STARTER',    'MONTHLY', 0, 'active worker', 29,   5, DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform-worker', 'GROWTH',     'MONTHLY', 0, 'active worker', 25,  25, DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform-worker', 'BUSINESS',   'MONTHLY', 0, 'active worker', 19, 100, DATE '2027-01-01', 'Proposal of 26 Dec 2026'),
       ('platform-worker', 'ENTERPRISE', 'MONTHLY', 0, 'active worker', 12, 500, DATE '2027-01-01', 'Proposal of 26 Dec 2026')
ON CONFLICT DO NOTHING;

-- ── Every change to a subscription, append only ──────────────────────────────────────────────────────────────────────
CREATE TABLE subscription_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants (id),
    kind        VARCHAR(40) NOT NULL,
    module_key  VARCHAR(50),
    actor_kind  VARCHAR(10) NOT NULL CHECK (actor_kind IN ('CUSTOMER', 'STAFF', 'SYSTEM')),
    actor_id    UUID,
    reason      VARCHAR(500),
    before      JSONB,
    after       JSONB,
    monthly_change NUMERIC(12,2),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_subscription_events_tenant ON subscription_events (tenant_id, created_at DESC);
CREATE FUNCTION subscription_events_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'subscription_events is append only'; END $$;
CREATE TRIGGER trg_subscription_events_append_only BEFORE UPDATE OR DELETE ON subscription_events
    FOR EACH ROW EXECUTE FUNCTION subscription_events_append_only();

-- ── Invoices ─────────────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE billing_invoices (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_number  VARCHAR(30)  NOT NULL UNIQUE,
    tenant_id       UUID         NOT NULL REFERENCES tenants (id),
    tenant_name     VARCHAR(255) NOT NULL,
    tenant_email    VARCHAR(255) NOT NULL,
    tenant_vat_number VARCHAR(20),
    kind            VARCHAR(10)  NOT NULL CHECK (kind IN ('MONTHLY', 'CHANGE')),
    period_start    DATE         NOT NULL,
    period_label    VARCHAR(30)  NOT NULL,
    subtotal        NUMERIC(12,2) NOT NULL,
    vat_rate        NUMERIC(5,4)  NOT NULL,
    vat_amount      NUMERIC(12,2) NOT NULL,
    total           NUMERIC(12,2) NOT NULL,
    amount_paid     NUMERIC(12,2) NOT NULL DEFAULT 0,
    amount_credited NUMERIC(12,2) NOT NULL DEFAULT 0,
    status          VARCHAR(10)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SENT', 'PAID', 'CREDITED', 'VOID')),
    due_date        DATE         NOT NULL,
    sent_at         TIMESTAMPTZ,
    paid_at         TIMESTAMPTZ,
    change_id       UUID,
    pdf             BYTEA,
    imported        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      UUID,
    created_by_email VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (total = subtotal + vat_amount),
    CHECK (amount_paid >= 0 AND amount_credited >= 0 AND amount_credited <= total)
);
COMMENT ON COLUMN billing_invoices.imported IS 'Copied from admin_tenant_invoices by V1524. An unpaid one is reported but never starts the overdue process.';
CREATE UNIQUE INDEX ux_billing_invoices_month  ON billing_invoices (tenant_id, period_start) WHERE kind = 'MONTHLY' AND status <> 'VOID';
CREATE UNIQUE INDEX ux_billing_invoices_change ON billing_invoices (change_id) WHERE change_id IS NOT NULL AND status <> 'VOID';
CREATE INDEX idx_billing_invoices_tenant ON billing_invoices (tenant_id, created_at DESC);
CREATE INDEX idx_billing_invoices_unpaid ON billing_invoices (due_date) WHERE status = 'SENT';

CREATE TABLE billing_invoice_lines (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_id      UUID NOT NULL REFERENCES billing_invoices (id) ON DELETE CASCADE,
    line_no         INTEGER NOT NULL,
    kind            VARCHAR(12) NOT NULL CHECK (kind IN ('PLATFORM', 'MODULE', 'SEATS', 'WORKERS', 'PRORATION', 'TRIAL')),
    module_key      VARCHAR(80),
    tier_code       VARCHAR(30),
    description     VARCHAR(300) NOT NULL,
    quantity        INTEGER NOT NULL DEFAULT 1,
    unit_price      NUMERIC(12,2) NOT NULL,
    gross           NUMERIC(12,2) NOT NULL,
    discount_pct    NUMERIC(5,2)  NOT NULL DEFAULT 0,
    discount_amount NUMERIC(12,2) NOT NULL DEFAULT 0,
    discount_source VARCHAR(250),
    net             NUMERIC(12,2) NOT NULL,
    billed_every    VARCHAR(8) NOT NULL CHECK (billed_every IN ('MONTH', 'YEAR', 'ONCE')),
    period_from     DATE NOT NULL,
    period_to       DATE NOT NULL,
    source_id       UUID,
    UNIQUE (invoice_id, line_no),
    CHECK (net = gross - discount_amount),
    CHECK ((discount_amount = 0) OR (discount_source IS NOT NULL)),
    CHECK (period_to > period_from)
);
COMMENT ON COLUMN billing_invoice_lines.period_to IS 'Exclusive.';

-- Monthly revenue in one place (L4): what the invoices of the current period really charge, after discounts, before VAT. A yearly line counts for a
-- twelfth in each month it covers. One-off lines and void or fully credited invoices do not count. The admin dashboard and reports read this.
CREATE VIEW billing_monthly_revenue AS
SELECT i.tenant_id, l.kind, l.module_key, SUM(ROUND(l.net / CASE l.billed_every WHEN 'YEAR' THEN 12 ELSE 1 END, 2)) AS net
  FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id
 WHERE i.status NOT IN ('VOID', 'CREDITED') AND l.billed_every IN ('MONTH', 'YEAR')
   AND l.period_from <= (now() AT TIME ZONE 'Africa/Johannesburg')::date AND l.period_to > (now() AT TIME ZONE 'Africa/Johannesburg')::date
 GROUP BY i.tenant_id, l.kind, l.module_key;

CREATE SEQUENCE billing_credit_note_seq;
CREATE TABLE billing_credit_notes (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    credit_number VARCHAR(30) NOT NULL UNIQUE,
    invoice_id    UUID NOT NULL REFERENCES billing_invoices (id),
    tenant_id     UUID NOT NULL REFERENCES tenants (id),
    subtotal      NUMERIC(12,2) NOT NULL,
    vat_amount    NUMERIC(12,2) NOT NULL,
    total         NUMERIC(12,2) NOT NULL CHECK (total > 0),
    reason        VARCHAR(500) NOT NULL,
    status        VARCHAR(10) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED')),
    requested_by  UUID NOT NULL REFERENCES admin_users (id),
    requested_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by    UUID REFERENCES admin_users (id),
    decided_at    TIMESTAMPTZ,
    self_approved BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (total = subtotal + vat_amount),
    CHECK ((status = 'REQUESTED') = (decided_by IS NULL)),
    CHECK (decided_by IS DISTINCT FROM requested_by OR self_approved OR status = 'REJECTED')
);
CREATE INDEX idx_billing_credit_notes_invoice ON billing_credit_notes (invoice_id);

CREATE TABLE billing_payments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL REFERENCES tenants (id),
    invoice_id      UUID NOT NULL REFERENCES billing_invoices (id),
    amount          NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    method          VARCHAR(20) NOT NULL CHECK (method IN ('EFT', 'CARD', 'DEBIT_ORDER', 'OTHER', 'IMPORTED')),
    reference       VARCHAR(100),
    received_on     DATE NOT NULL,
    idempotency_key VARCHAR(100),
    recorded_by     UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (invoice_id, idempotency_key)
);
CREATE INDEX idx_billing_payments_tenant ON billing_payments (tenant_id, received_on DESC);

-- ── What still has to be charged, and what was measured ──────────────────────────────────────────────────────────────
CREATE TABLE billing_unbilled_periods (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants (id),
    module_key  VARCHAR(50) NOT NULL,
    from_date   DATE NOT NULL,
    period_from DATE NOT NULL,
    period_to   DATE NOT NULL,
    full_amount NUMERIC(12,2) NOT NULL CHECK (full_amount >= 0),
    tier_code   VARCHAR(30),
    invoice_id  UUID REFERENCES billing_invoices (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (from_date >= period_from AND from_date < period_to)
);
COMMENT ON TABLE billing_unbilled_periods IS 'A module that started during a month: the days from from_date to the end of its period are charged once, on the next invoice, from the price at the start (full_amount for the whole period).';
CREATE UNIQUE INDEX ux_billing_unbilled_periods ON billing_unbilled_periods (tenant_id, module_key, from_date);
CREATE INDEX idx_billing_unbilled_open ON billing_unbilled_periods (tenant_id) WHERE invoice_id IS NULL;

CREATE TABLE billing_meter_readings (
    tenant_id   UUID NOT NULL REFERENCES tenants (id),
    meter       VARCHAR(40) NOT NULL,
    period      CHAR(7) NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity >= 0),
    recorded_by UUID,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, meter, period)
);

-- ── Customer changes ─────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE billing_quotes (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants (id),
    changes     JSONB NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    result      JSONB
);
CREATE INDEX idx_billing_quotes_tenant ON billing_quotes (tenant_id);

CREATE TABLE billing_changes (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL REFERENCES tenants (id),
    quote_id     UUID NOT NULL REFERENCES billing_quotes (id),
    kind         VARCHAR(20) NOT NULL,
    module_key   VARCHAR(50) NOT NULL,
    tier_code    VARCHAR(30),
    effective_on DATE NOT NULL,
    status       VARCHAR(10) NOT NULL CHECK (status IN ('SCHEDULED', 'APPLIED', 'UNDONE')),
    before       JSONB,
    created_by   UUID,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at   TIMESTAMPTZ
);
CREATE INDEX idx_billing_changes_tenant ON billing_changes (tenant_id, created_at DESC);
CREATE UNIQUE INDEX ux_billing_changes_scheduled ON billing_changes (tenant_id, module_key) WHERE status = 'SCHEDULED';

-- ── Copy the old invoices, then keep the old table to read ───────────────────────────────────────────────────────────
INSERT INTO billing_invoices (id, invoice_number, tenant_id, tenant_name, tenant_email, kind, period_start, period_label, subtotal, vat_rate, vat_amount, total,
                              amount_paid, status, due_date, sent_at, paid_at, pdf, imported, created_by, created_by_email, created_at, updated_at)
SELECT id, invoice_number, tenant_id, tenant_name, tenant_email, 'MONTHLY', make_date(period_year, period_month, 1), period_label, subtotal, vat_rate,
       total - subtotal, total, CASE WHEN status = 'PAID' THEN total ELSE 0 END, status, COALESCE(due_date, make_date(period_year, period_month, 1) + 30),
       sent_at, paid_at, CASE WHEN pdf_base64 IS NULL THEN NULL ELSE decode(pdf_base64, 'base64') END, TRUE, generated_by, generated_by_email, created_at, updated_at
  FROM admin_tenant_invoices;

INSERT INTO billing_invoice_lines (invoice_id, line_no, kind, module_key, description, unit_price, gross, net, billed_every, period_from, period_to)
SELECT i.id, l.n, CASE WHEN l.v ->> 'status' = 'TRIAL' THEN 'TRIAL' WHEN l.v ->> 'moduleKey' LIKE '%:upgrade-adjustment' THEN 'PRORATION' ELSE 'MODULE' END,
       left(l.v ->> 'moduleKey', 80), left(COALESCE(l.v ->> 'name', l.v ->> 'moduleKey', 'Module'), 300), p.price, p.price, p.price,
       CASE WHEN l.v ->> 'moduleKey' LIKE '%:upgrade-adjustment' THEN 'ONCE' ELSE 'MONTH' END, i.period_start, (i.period_start + INTERVAL '1 month')::date
  FROM billing_invoices i JOIN admin_tenant_invoices a ON a.id = i.id
 CROSS JOIN LATERAL jsonb_array_elements(a.line_items) WITH ORDINALITY l(v, n)
 CROSS JOIN LATERAL (SELECT COALESCE((l.v ->> 'price')::numeric, 0)::numeric(12,2) AS price) p
 WHERE jsonb_typeof(a.line_items) = 'array';

INSERT INTO billing_payments (tenant_id, invoice_id, amount, method, reference, received_on)
SELECT tenant_id, id, total, 'IMPORTED', 'Marked paid before V1524', COALESCE(paid_at::date, period_start) FROM billing_invoices WHERE imported AND status = 'PAID' AND total > 0;

CREATE FUNCTION admin_tenant_invoices_read_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'admin_tenant_invoices is kept to read only. Use billing_invoices.'; END $$;
CREATE TRIGGER trg_admin_tenant_invoices_read_only BEFORE INSERT OR UPDATE OR DELETE ON admin_tenant_invoices
    FOR EACH ROW EXECUTE FUNCTION admin_tenant_invoices_read_only();
