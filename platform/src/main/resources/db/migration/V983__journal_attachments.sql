-- Supporting documents (invoices, statements, approvals) kept against a journal entry.
CREATE TABLE IF NOT EXISTS acc_journal_attachments (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    journal_id   UUID NOT NULL REFERENCES acc_journal_entries(id),
    file_name    VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   BIGINT NOT NULL,
    storage_key  VARCHAR(500) NOT NULL,
    uploaded_by  UUID,
    uploaded_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at   TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_acc_journal_attachments_journal ON acc_journal_attachments (tenant_id, journal_id) WHERE deleted_at IS NULL;
