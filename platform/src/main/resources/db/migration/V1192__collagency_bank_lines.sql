-- Collections Agency: lines from the trust bank account's statement, kept only to check that the receipts staff recorded
-- really arrived. These are evidence for matching, not accounting entries: nothing here posts to any ledger.
CREATE TABLE IF NOT EXISTS collagency_bank_imports (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    file_name     VARCHAR(255),
    line_count    INTEGER NOT NULL,
    skipped_count INTEGER NOT NULL DEFAULT 0,
    imported_by   UUID,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS collagency_bank_lines (
    id                     UUID PRIMARY KEY,
    tenant_id              UUID NOT NULL,
    import_id              UUID NOT NULL,
    line_hash              VARCHAR(64) NOT NULL,
    line_date              DATE NOT NULL,
    description            TEXT,
    reference              VARCHAR(255),
    amount                 NUMERIC(15,2) NOT NULL,
    status                 VARCHAR(10) NOT NULL DEFAULT 'UNMATCHED',
    matched_transaction_id UUID,
    match_kind             VARCHAR(10),
    ignore_reason          TEXT,
    decided_by             UUID,
    decided_at             TIMESTAMPTZ,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_collagency_bank_status CHECK (status IN ('UNMATCHED', 'MATCHED', 'IGNORED')),
    CONSTRAINT chk_collagency_bank_matched CHECK (status <> 'MATCHED' OR (matched_transaction_id IS NOT NULL AND match_kind IN ('AUTO', 'MANUAL'))),
    CONSTRAINT chk_collagency_bank_unmatched CHECK (status = 'MATCHED' OR matched_transaction_id IS NULL),
    CONSTRAINT chk_collagency_bank_ignored CHECK (status <> 'IGNORED' OR (ignore_reason IS NOT NULL AND ignore_reason <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_bank_line_hash ON collagency_bank_lines (tenant_id, line_hash);
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_bank_line_txn ON collagency_bank_lines (tenant_id, matched_transaction_id) WHERE matched_transaction_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_collagency_bank_lines_status ON collagency_bank_lines (tenant_id, status, line_date);
