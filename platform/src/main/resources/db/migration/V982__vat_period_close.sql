-- Closing a VAT period (audit section 2).
--
-- A period can now be closed only with a VAT201 attached that still agrees with the ledger, and once closed it takes no
-- journals dated inside it until it is reopened with a reason. This records what the close and the reopen need:
--   vat201_attached_at  when the VAT201 was attached (null = not attached, or the entries changed since)
--   vat201_entries      what the preparer entered for the boxes the ledger cannot supply (JSON)
--   vat201_snapshot     the return as it was when it was attached: ledger totals, entries and every box (JSON)
--   closed_at/by        who closed it and when. A period is locked only while closed_at is set, so a period closed under
--                       the old rules (no closed_at) stays closed in status but does not lock the ledger until it is
--                       reopened and closed again.
--   reopened_at/by, reopen_reason   the last reopen, with the reason
--
-- Safe to run again.

ALTER TABLE acc_vat_periods
    ADD COLUMN IF NOT EXISTS vat201_attached_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS vat201_entries     JSONB,
    ADD COLUMN IF NOT EXISTS vat201_snapshot    JSONB,
    ADD COLUMN IF NOT EXISTS closed_at          TIMESTAMP,
    ADD COLUMN IF NOT EXISTS closed_by          UUID,
    ADD COLUMN IF NOT EXISTS reopened_at        TIMESTAMP,
    ADD COLUMN IF NOT EXISTS reopened_by        UUID,
    ADD COLUMN IF NOT EXISTS reopen_reason      TEXT;

-- Looked up on every journal: is this date inside a closed VAT period?
CREATE INDEX IF NOT EXISTS idx_acc_vat_periods_locked
    ON acc_vat_periods (tenant_id, period_start, period_end)
    WHERE closed_at IS NOT NULL AND status IN ('CLOSED', 'SUBMITTED');
