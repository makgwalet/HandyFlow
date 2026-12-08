-- V1155: journals and bank payments imported from outside the platform (for example another system the audit team gets a file from), gap G19.
-- Imported rows are read only by the company's own monitoring rules. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_import_batches (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    kind        VARCHAR(10)  NOT NULL CHECK (kind IN ('JOURNAL', 'BANK')),
    file_name   VARCHAR(200) NOT NULL,
    row_count   INTEGER      NOT NULL CHECK (row_count > 0),
    note        VARCHAR(300),
    imported_by UUID,
    imported_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_import_batches_tenant ON audit_import_batches (tenant_id, imported_at DESC);
CREATE TABLE IF NOT EXISTS audit_import_rows (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    batch_id    UUID          NOT NULL REFERENCES audit_import_batches (id) ON DELETE CASCADE,
    tenant_id   UUID          NOT NULL,
    kind        VARCHAR(10)   NOT NULL,
    row_no      INTEGER       NOT NULL,
    entry_date  DATE          NOT NULL,
    number      VARCHAR(60),
    amount      NUMERIC(18,2) NOT NULL,
    entry_type  VARCHAR(10),
    description VARCHAR(300),
    reference   VARCHAR(100)
);
CREATE INDEX IF NOT EXISTS idx_audit_import_rows_scan ON audit_import_rows (tenant_id, kind, entry_date);
