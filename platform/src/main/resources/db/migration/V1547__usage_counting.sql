-- Counting what companies use, once a month and for each module, and charging the units above the included number. Owner decisions of 31 December 2026
-- (docs/commercial/HANDYFLOW_COMMERCIAL_PRICING_V2.md, HANDYFLOW_PLATFORM_SEAT_CREDIT_RULES.md).
--
-- 1) billing_meter_readings (V1524) also holds a module's count, with the price, the included number and the tier as they were when it was counted. That is what the
--    invoice uses. Older rows (ACTIVE_WORKERS) were entered by staff and stay as they are.
-- 2) A reading that is on an invoice cannot be changed. Voiding the invoice frees it.
-- 3) A new kind of invoice line, UNITS. 4) Which company was told at 80, 90 and 100%, so nobody is told twice.
-- Nothing is charged by this migration: there is no approved price for a unit yet.
--
-- Way back (only while no invoice has a UNITS line):
--   DROP TRIGGER trg_meter_reading_invoiced ON billing_meter_readings; DROP FUNCTION hf_meter_reading_invoiced();
--   DELETE FROM billing_meter_readings WHERE module_key IS NOT NULL;
--   ALTER TABLE billing_meter_readings DROP COLUMN id, DROP COLUMN source, DROP COLUMN module_key, DROP COLUMN tier_code, DROP COLUMN tier_name, DROP COLUMN units_included, DROP COLUMN unit_amount,
--     DROP COLUMN charge, DROP COLUMN paid_from, DROP COLUMN counted;
--   DROP INDEX idx_billing_invoice_lines_units; ALTER TABLE billing_invoice_lines DROP CONSTRAINT billing_invoice_lines_kind_check;
--   ALTER TABLE billing_invoice_lines ADD CONSTRAINT billing_invoice_lines_kind_check CHECK (kind IN ('PLATFORM', 'MODULE', 'SEATS', 'WORKERS', 'PRORATION', 'TRIAL'));
--   DELETE FROM hf_rls_tables WHERE table_name = 'billing_usage_notices'; DROP TABLE billing_usage_notices;
--   DELETE FROM flyway_schema_history WHERE version = '1547';

ALTER TABLE billing_meter_readings
    ADD COLUMN id             UUID NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN source         VARCHAR(8) NOT NULL DEFAULT 'ENTERED' CHECK (source IN ('COUNTED', 'ENTERED')),
    ADD COLUMN module_key     VARCHAR(50),
    ADD COLUMN tier_code      VARCHAR(30),
    ADD COLUMN tier_name      VARCHAR(80),
    ADD COLUMN units_included INTEGER,
    ADD COLUMN unit_amount    NUMERIC(12,2),
    ADD COLUMN charge         BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN paid_from      DATE,
    ADD COLUMN counted        UUID[],
    ADD CONSTRAINT ck_meter_reading_module CHECK (module_key IS NULL OR meter = 'UNITS:' || module_key),
    ADD CONSTRAINT ck_meter_reading_charge CHECK (NOT charge OR (module_key IS NOT NULL AND unit_amount IS NOT NULL AND paid_from IS NOT NULL));
CREATE UNIQUE INDEX ux_billing_meter_readings_id ON billing_meter_readings (id);
CREATE INDEX idx_billing_meter_readings_period ON billing_meter_readings (period, module_key) WHERE module_key IS NOT NULL;
COMMENT ON COLUMN billing_meter_readings.charge IS 'The company paid for the module on a tier with a unit price at the end of the month. FALSE: counted for information only';
COMMENT ON COLUMN billing_meter_readings.paid_from IS 'First day of the month on which the module was paid for; a module that started on the 20th pays for the days from the 20th';
COMMENT ON COLUMN billing_meter_readings.counted IS 'Which records were counted: users for a module that charges for seats, otherwise clients, cases and so on. Numbers only, no personal data. Empty when staff entered the number';

ALTER TABLE billing_invoice_lines DROP CONSTRAINT billing_invoice_lines_kind_check;
ALTER TABLE billing_invoice_lines ADD CONSTRAINT billing_invoice_lines_kind_check CHECK (kind IN ('PLATFORM', 'MODULE', 'SEATS', 'WORKERS', 'PRORATION', 'TRIAL', 'UNITS'));
CREATE INDEX idx_billing_invoice_lines_units ON billing_invoice_lines (source_id) WHERE kind = 'UNITS';

CREATE FUNCTION hf_meter_reading_invoiced() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF EXISTS (SELECT 1 FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id WHERE l.source_id = OLD.id AND l.kind = 'UNITS' AND i.status <> 'VOID') THEN
        RAISE EXCEPTION 'This number is on an invoice and cannot be changed' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $fn$;
CREATE TRIGGER trg_meter_reading_invoiced BEFORE UPDATE ON billing_meter_readings FOR EACH ROW WHEN (OLD.module_key IS NOT NULL) EXECUTE FUNCTION hf_meter_reading_invoiced();

CREATE TABLE billing_usage_notices (
    tenant_id  UUID NOT NULL REFERENCES tenants (id),
    module_key VARCHAR(50) NOT NULL,
    period     CHAR(7) NOT NULL,
    level      INTEGER NOT NULL CHECK (level IN (80, 90, 100)),
    used       INTEGER NOT NULL,
    included   INTEGER NOT NULL,
    sent_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, module_key, period, level)
);
INSERT INTO hf_rls_tables (table_name, module) VALUES ('billing_usage_notices', 'billing') ON CONFLICT DO NOTHING;
SELECT hf_rls_put('billing_usage_notices');
