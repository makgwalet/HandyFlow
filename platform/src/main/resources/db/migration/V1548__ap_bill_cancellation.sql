-- Cancelling an approved supplier bill: who asked, why, who agreed, and the journal that took the bill out of the ledger again.
-- Only new, empty columns. Bills that were cancelled before keep them empty; GET /api/v1/ap/reports/cancelled-with-journal lists the ones whose journal still counts.
--
-- Way back (the reasons and names are lost; the reversal journals stay):
--   ALTER TABLE ap_bills DROP COLUMN cancel_reason, DROP COLUMN cancel_asked_by, DROP COLUMN cancel_asked_at, DROP COLUMN cancelled_by, DROP COLUMN cancelled_at, DROP COLUMN cancel_journal_id;
--   DELETE FROM flyway_schema_history WHERE version = '1548';

ALTER TABLE ap_bills
    ADD COLUMN cancel_reason     VARCHAR(500),
    ADD COLUMN cancel_asked_by   UUID,
    ADD COLUMN cancel_asked_at   TIMESTAMPTZ,
    ADD COLUMN cancelled_by      UUID,
    ADD COLUMN cancelled_at      TIMESTAMPTZ,
    ADD COLUMN cancel_journal_id UUID;
COMMENT ON COLUMN ap_bills.cancel_asked_at IS 'Set while the cancellation of an approved bill waits for a second person, and kept once it is cancelled';
COMMENT ON COLUMN ap_bills.cancel_journal_id IS 'The reversal of journal_entry_id. Empty when the bill never had a journal, for example without Accounting';
