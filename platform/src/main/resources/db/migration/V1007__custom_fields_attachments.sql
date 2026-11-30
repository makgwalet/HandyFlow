-- Custom fields a company adds to its quotes and invoices, the values on each document, and files attached to documents.
CREATE TABLE inv_custom_field (
    id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    applies_to  VARCHAR(10)  NOT NULL,
    label       VARCHAR(60)  NOT NULL,
    field_type  VARCHAR(10)  NOT NULL,
    required    BOOLEAN      NOT NULL DEFAULT FALSE,
    print       BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order  INT          NOT NULL DEFAULT 0,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT pk_inv_custom_field PRIMARY KEY (id),
    CONSTRAINT chk_inv_custom_field_applies CHECK (applies_to IN ('INVOICE','QUOTE')),
    CONSTRAINT chk_inv_custom_field_type CHECK (field_type IN ('TEXT','NUMBER','DATE'))
);
CREATE INDEX idx_inv_custom_field_tenant ON inv_custom_field(tenant_id, applies_to);

CREATE TABLE inv_custom_value (
    tenant_id   UUID         NOT NULL,
    document_id UUID         NOT NULL,
    field_id    UUID         NOT NULL,
    value       VARCHAR(200) NOT NULL,
    CONSTRAINT pk_inv_custom_value PRIMARY KEY (tenant_id, document_id, field_id),
    CONSTRAINT fk_inv_custom_value_field FOREIGN KEY (field_id) REFERENCES inv_custom_field(id)
);

CREATE TABLE inv_attachment (
    id           UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    document_type VARCHAR(10) NOT NULL,
    document_id  UUID         NOT NULL,
    file_name    VARCHAR(255) NOT NULL,
    content_type VARCHAR(100),
    size_bytes   BIGINT       NOT NULL,
    storage_key  VARCHAR(500) NOT NULL,
    uploaded_by  UUID,
    uploaded_at  TIMESTAMP    NOT NULL DEFAULT now(),
    deleted_at   TIMESTAMP,
    CONSTRAINT pk_inv_attachment PRIMARY KEY (id),
    CONSTRAINT chk_inv_attachment_type CHECK (document_type IN ('INVOICE','QUOTE'))
);
CREATE INDEX idx_inv_attachment_doc ON inv_attachment(tenant_id, document_type, document_id);
