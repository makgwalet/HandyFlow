-- Bookkeeping BK-10 / audit B13: a bank reconciliation is a record, not just a count of ticked lines.
-- One signed-off record per bank account per month holds the statement's own opening and closing balances, what the
-- imported lines add up to, what the books say, what was still open, who signed and any reason given. Signing again
-- supersedes the earlier record, which stays for history. Re-runnable.
CREATE TABLE IF NOT EXISTS bk_reconciliations (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id              UUID NOT NULL,
    client_id              UUID NOT NULL REFERENCES bk_clients(id),
    bank_account_id        UUID NOT NULL REFERENCES bk_bank_accounts(id),
    period_year            INT  NOT NULL,
    period_month           INT  NOT NULL CHECK (period_month BETWEEN 1 AND 12),
    statement_opening      NUMERIC(15,2) NOT NULL,
    statement_closing      NUMERIC(15,2) NOT NULL,
    lines_in               NUMERIC(15,2) NOT NULL,
    lines_out              NUMERIC(15,2) NOT NULL,
    statement_difference   NUMERIC(15,2) NOT NULL,
    book_balance           NUMERIC(15,2),
    book_difference        NUMERIC(15,2),
    unreconciled_count     INT NOT NULL,
    note                   TEXT,
    signed_by              UUID,
    signed_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    superseded_at          TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_reconciliations_current
    ON bk_reconciliations (bank_account_id, period_year, period_month) WHERE superseded_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_bk_reconciliations_client ON bk_reconciliations (tenant_id, client_id);
