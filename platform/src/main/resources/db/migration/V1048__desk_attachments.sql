-- Desk phase 3b: real ticket attachments. The V36 table existed but nothing used it (it held base64 text).
-- Files now live in the platform file store; the row keeps the key, a checksum and the scan result.
ALTER TABLE desk_attachments ALTER COLUMN file_url DROP NOT NULL;
ALTER TABLE desk_attachments
    ADD COLUMN storage_key      TEXT,
    ADD COLUMN sha256           VARCHAR(64),
    ADD COLUMN scan_status      VARCHAR(10) NOT NULL DEFAULT 'SKIPPED' CHECK (scan_status IN ('CLEAN','SKIPPED')),
    ADD COLUMN uploaded_by_type VARCHAR(10) NOT NULL DEFAULT 'STAFF'   CHECK (uploaded_by_type IN ('STAFF','CUSTOMER')),
    ADD COLUMN shared           BOOLEAN     NOT NULL DEFAULT FALSE;
CREATE INDEX idx_desk_attachments_tenant ON desk_attachments (tenant_id, ticket_id);
