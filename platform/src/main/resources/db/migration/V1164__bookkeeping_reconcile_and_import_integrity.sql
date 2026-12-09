-- Bookkeeping audit B1, B2, B3: statement import record, optimistic lock on bank lines, one bank line per journal line.

CREATE TABLE IF NOT EXISTS bk_statement_imports (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    client_id       UUID NOT NULL REFERENCES bk_clients(id),
    bank_account_id UUID NOT NULL REFERENCES bk_bank_accounts(id),
    file_sha256     VARCHAR(64) NOT NULL,
    row_count       INT NOT NULL,
    imported_count  INT NOT NULL,
    skipped_count   INT NOT NULL,
    imported_by     UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_statement_imports_file ON bk_statement_imports (bank_account_id, file_sha256);
CREATE INDEX IF NOT EXISTS idx_bk_statement_imports_tenant ON bk_statement_imports (tenant_id, client_id);

ALTER TABLE bk_bank_transactions ADD COLUMN IF NOT EXISTS import_id UUID REFERENCES bk_statement_imports(id);
ALTER TABLE bk_bank_transactions ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- A journal line may be matched to one bank line only. If old data already breaks that, leave the index out (the
-- service still refuses new double matches) and say so; the pairs are listed by the query in docs/bookkeeping.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM bk_bank_transactions WHERE journal_line_id IS NOT NULL
               GROUP BY journal_line_id HAVING COUNT(*) > 1) THEN
        RAISE NOTICE 'bk_bank_transactions already has journal lines matched more than once; unique index not created';
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_bank_tx_journal_line
            ON bk_bank_transactions (journal_line_id) WHERE journal_line_id IS NOT NULL;
    END IF;
END $$;
