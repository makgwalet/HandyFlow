-- Accounts Payable: who changed what on a bill, who released a payment batch and who took its bank file, and a switch per company for the stricter payment checks.
-- Nothing changes for a company until it switches the checks on (docs/ap/PAYMENT_CONTROLS.md). Edits made before this version were not kept, so they cannot be shown or used.
--
-- Way back (first go back to the code before this version):
--   DELETE FROM hf_rls_tables WHERE table_name IN ('ap_bill_events', 'ap_payment_check_changes');
--   DROP TABLE ap_bill_events; DROP TABLE ap_payment_check_changes; DROP FUNCTION ap_append_only(); ALTER TABLE ap_bills DROP CONSTRAINT uq_ap_bills_tenant_id;
--   ALTER TABLE ap_eft_batches DROP COLUMN released_by, DROP COLUMN exported_by, DROP COLUMN exported_at, DROP COLUMN export_sha256, DROP COLUMN export_count;
--   ALTER TABLE ap_recurring_bill_templates DROP COLUMN amount_changed_by;
--   DELETE FROM flyway_schema_history WHERE version = '1557';
-- This throws the history of the bills away. Keep a copy first: COPY ap_bill_events TO STDOUT;

ALTER TABLE ap_bills ADD CONSTRAINT uq_ap_bills_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE ap_bill_events (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL REFERENCES tenants (id),
    bill_id       UUID NOT NULL,
    event         VARCHAR(30) NOT NULL,
    changes       JSONB,
    money_changed BOOLEAN NOT NULL DEFAULT FALSE,
    reason        VARCHAR(500),
    actor_id      UUID,
    at            TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT fk_ap_bill_events_bill FOREIGN KEY (tenant_id, bill_id) REFERENCES ap_bills (tenant_id, id)
);
CREATE INDEX idx_ap_bill_events_bill ON ap_bill_events (tenant_id, bill_id, at);
COMMENT ON TABLE ap_bill_events IS 'What people did to a bill. Rows are only added';
COMMENT ON COLUMN ap_bill_events.changes IS 'Each field that changed: {"amount": ["100.00", "900.00"]}, old value first';
COMMENT ON COLUMN ap_bill_events.money_changed IS 'The amount, VAT, supplier, bill date or due date changed. Whoever did that does not approve the bill';

CREATE TABLE ap_payment_check_changes (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL REFERENCES tenants (id),
    strict     BOOLEAN NOT NULL,
    reason     VARCHAR(500),
    changed_by UUID,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX idx_ap_payment_check_changes_tenant ON ap_payment_check_changes (tenant_id, changed_at DESC);
COMMENT ON TABLE ap_payment_check_changes IS 'When a company switched the stricter payment checks on. The last row counts. No row: off';

CREATE FUNCTION ap_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% keeps a history: rows are added, never changed or removed', TG_TABLE_NAME;
END $$;
CREATE TRIGGER trg_ap_bill_events_append_only BEFORE UPDATE OR DELETE ON ap_bill_events FOR EACH ROW EXECUTE FUNCTION ap_append_only();
CREATE TRIGGER trg_ap_bill_events_no_truncate BEFORE TRUNCATE ON ap_bill_events FOR EACH STATEMENT EXECUTE FUNCTION ap_append_only();
CREATE TRIGGER trg_ap_payment_check_changes_append_only BEFORE UPDATE OR DELETE ON ap_payment_check_changes FOR EACH ROW EXECUTE FUNCTION ap_append_only();

INSERT INTO hf_rls_tables (table_name, module) VALUES ('ap_bill_events', 'ap'), ('ap_payment_check_changes', 'ap');
SELECT hf_rls_put('ap_bill_events');
SELECT hf_rls_put('ap_payment_check_changes');

ALTER TABLE ap_eft_batches
    ADD COLUMN released_by   UUID,
    ADD COLUMN exported_by   UUID,
    ADD COLUMN exported_at   TIMESTAMPTZ,
    ADD COLUMN export_sha256 CHAR(64),
    ADD COLUMN export_count  INT NOT NULL DEFAULT 0;
COMMENT ON COLUMN ap_eft_batches.export_sha256 IS 'SHA-256 of the last bank file taken for this batch. Every time it was taken is in the audit trail (AP_BATCH_EXPORTED)';

ALTER TABLE ap_recurring_bill_templates ADD COLUMN amount_changed_by UUID;
COMMENT ON COLUMN ap_recurring_bill_templates.amount_changed_by IS 'Who last changed the amount or VAT. The bills made from it count as captured by this person, or else by whoever made the template';
