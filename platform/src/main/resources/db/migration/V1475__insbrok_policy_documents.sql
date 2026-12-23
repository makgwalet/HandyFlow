-- Insurance Brokerage: files kept against a policy (schedule, certificate and so on). A file is private to staff until someone shares it with the client,
-- which is a separate step that can be undone. The file itself lives in file storage; only its key is here. File names hold no identity numbers (checked in code).

CREATE TABLE IF NOT EXISTS insbrok_policy_documents (
    id                 UUID         PRIMARY KEY,
    tenant_id          UUID         NOT NULL,
    policy_id          UUID         NOT NULL REFERENCES insbrok_policies (id),
    doc_type           VARCHAR(30)  NOT NULL CHECK (doc_type IN ('SCHEDULE','CERTIFICATE','INVOICE','ENDORSEMENT','VALUATION','OTHER')),
    file_name          VARCHAR(200) NOT NULL,
    content_type       VARCHAR(150),
    size_bytes         BIGINT       NOT NULL CHECK (size_bytes > 0),
    storage_key        VARCHAR(500) NOT NULL,
    shared_with_client BOOLEAN      NOT NULL DEFAULT FALSE,
    shared_at          TIMESTAMPTZ,
    uploaded_by        UUID,
    uploaded_name      VARCHAR(150),
    uploaded_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_policy_documents_policy ON insbrok_policy_documents (tenant_id, policy_id, uploaded_at DESC);
