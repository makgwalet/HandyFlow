-- The notes a new invoice or quote starts with, set once for the company in Settings.
-- The editor fills them in for a NEW document, where the person can change or clear them; existing documents are untouched.
CREATE TABLE IF NOT EXISTS inv_document_defaults (
    tenant_id     UUID         NOT NULL PRIMARY KEY,
    invoice_notes TEXT,
    quote_notes   TEXT,
    updated_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_by    UUID
);
