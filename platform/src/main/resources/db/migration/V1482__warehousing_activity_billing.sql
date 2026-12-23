-- Warehousing activity rate cards, part 1 (docs/warehousing/WAREHOUSING_AUDIT_2026-12-23.md, plan item B5).
--
-- A client can be charged for work done (a receipt, an order, an order line, a unit picked, a carton packed, or a manual service),
-- not only for storage. This migration adds the tables only. Nothing is charged by it:
--   * whse_clients.activity_billing is FALSE for every client, so no client is affected until the owner switches it on.
--   * whse_activity_rates holds the client's own price per event, effective-dated and never edited (a new price is a new row).
--     No price is built in. An event with no price in force charges nothing.
--   * whse_activity_accruals holds one row per event that was charged, with the price frozen on it. The figures cannot change after
--     creation (a trigger enforces it); the only later change is linking the row to the invoice that billed it.
-- Part 1 (this patch) adds the tables, the price list, the switch and manual charges. Later patches accrue events and put the
-- accruals on the invoice. Pallets received are not an event: receiving does not record pallets yet.
-- Safe to run twice.

ALTER TABLE whse_clients ADD COLUMN IF NOT EXISTS activity_billing BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS whse_activity_rates (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    client_id      UUID NOT NULL REFERENCES whse_clients (id),
    event_type     VARCHAR(20) NOT NULL CHECK (event_type IN ('RECEIPT', 'ORDER', 'ORDER_LINE', 'UNIT_PICKED', 'CARTON_PACKED')),
    unit_price     NUMERIC(14,4) NOT NULL CHECK (unit_price >= 0),
    effective_from DATE NOT NULL,
    note           VARCHAR(300),
    created_by     UUID NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_activity_rate UNIQUE (tenant_id, client_id, event_type, effective_from)
);
CREATE INDEX IF NOT EXISTS idx_whse_activity_rates_client ON whse_activity_rates (tenant_id, client_id, event_type, effective_from);

CREATE TABLE IF NOT EXISTS whse_activity_accruals (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    client_id          UUID NOT NULL REFERENCES whse_clients (id),
    event_type         VARCHAR(20) NOT NULL CHECK (event_type IN ('RECEIPT', 'ORDER', 'ORDER_LINE', 'UNIT_PICKED', 'CARTON_PACKED', 'MANUAL')),
    event_date         DATE NOT NULL,
    source_type        VARCHAR(30) NOT NULL,
    source_id          UUID NOT NULL,
    quantity           NUMERIC(14,3) NOT NULL CHECK (quantity > 0),
    unit_price         NUMERIC(14,4) NOT NULL CHECK (unit_price >= 0),
    amount             NUMERIC(15,4) NOT NULL CHECK (amount >= 0),
    description        VARCHAR(200),
    rate_id            UUID REFERENCES whse_activity_rates (id),
    created_by         UUID,
    billing_invoice_id UUID REFERENCES whse_billing_invoices (id),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_whse_activity_accrual UNIQUE (tenant_id, event_type, source_type, source_id),
    CONSTRAINT chk_whse_activity_amount CHECK (amount = round(quantity * unit_price, 4)),
    CONSTRAINT chk_whse_activity_manual CHECK ((event_type = 'MANUAL') = (description IS NOT NULL AND rate_id IS NULL AND created_by IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_whse_activity_accruals_unbilled ON whse_activity_accruals (tenant_id, client_id, event_date) WHERE billing_invoice_id IS NULL;
CREATE INDEX IF NOT EXISTS idx_whse_activity_accruals_invoice ON whse_activity_accruals (billing_invoice_id) WHERE billing_invoice_id IS NOT NULL;

CREATE OR REPLACE FUNCTION whse_activity_rates_guard() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'whse_activity_rates rows cannot be changed or deleted; add a new price instead';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_whse_activity_rates_guard ON whse_activity_rates;
CREATE TRIGGER trg_whse_activity_rates_guard BEFORE UPDATE OR DELETE ON whse_activity_rates
    FOR EACH ROW EXECUTE FUNCTION whse_activity_rates_guard();

CREATE OR REPLACE FUNCTION whse_activity_accruals_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'whse_activity_accruals rows cannot be deleted';
    END IF;
    IF NEW.tenant_id <> OLD.tenant_id OR NEW.client_id <> OLD.client_id OR NEW.event_type <> OLD.event_type
       OR NEW.event_date <> OLD.event_date OR NEW.source_type <> OLD.source_type OR NEW.source_id <> OLD.source_id
       OR NEW.quantity <> OLD.quantity OR NEW.unit_price <> OLD.unit_price OR NEW.amount <> OLD.amount
       OR NEW.description IS DISTINCT FROM OLD.description THEN
        RAISE EXCEPTION 'whse_activity_accruals figures are immutable';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_whse_activity_accruals_guard ON whse_activity_accruals;
CREATE TRIGGER trg_whse_activity_accruals_guard BEFORE UPDATE OR DELETE ON whse_activity_accruals
    FOR EACH ROW EXECUTE FUNCTION whse_activity_accruals_guard();
