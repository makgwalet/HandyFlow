-- Files a client sends from the portal in answer to a practice request (a missing document or a question). The bytes live in the shared
-- file storage; this table holds only the storage key and what the practice needs to show and fetch the file. Nothing else changes.
CREATE TABLE IF NOT EXISTS bk_client_query_files (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    client_id     UUID NOT NULL REFERENCES bk_clients (id),
    query_id      UUID NOT NULL REFERENCES bk_client_queries (id),
    storage_key   VARCHAR(500) NOT NULL,
    file_name     VARCHAR(200) NOT NULL,
    content_type  VARCHAR(100),
    size_bytes    BIGINT NOT NULL,
    uploaded_by   UUID NOT NULL,
    uploaded_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT bk_query_files_size_chk CHECK (size_bytes > 0)
);
CREATE INDEX IF NOT EXISTS idx_bk_query_files_query ON bk_client_query_files (tenant_id, query_id);
