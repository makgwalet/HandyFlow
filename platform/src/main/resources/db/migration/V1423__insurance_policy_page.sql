-- V1423__insurance_policy_page.sql
-- INS-2: schedule of items, contacts and documents per policy.

CREATE TABLE IF NOT EXISTS ins_policy_items (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    policy_id       UUID NOT NULL REFERENCES ins_policies (id) ON DELETE CASCADE,
    description     VARCHAR(300) NOT NULL,
    asset_type      VARCHAR(20),
    asset_reference VARCHAR(500),
    sum_insured     NUMERIC(15,2),
    notes           VARCHAR(1000),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_items_sum  CHECK (sum_insured IS NULL OR sum_insured >= 0),
    CONSTRAINT ck_ins_items_type CHECK (asset_type IS NULL OR asset_type IN ('VEHICLE','PROPERTY','EQUIPMENT','OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ins_items_policy ON ins_policy_items (tenant_id, policy_id);

CREATE TABLE IF NOT EXISTS ins_policy_contacts (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    policy_id   UUID NOT NULL REFERENCES ins_policies (id) ON DELETE CASCADE,
    role        VARCHAR(20) NOT NULL,
    name        VARCHAR(200) NOT NULL,
    phone       VARCHAR(50),
    email       VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_contacts_role CHECK (role IN ('BROKER','INSURER','CLAIMS','ASSESSOR','OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ins_contacts_policy ON ins_policy_contacts (tenant_id, policy_id);

CREATE TABLE IF NOT EXISTS ins_policy_documents (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    policy_id     UUID NOT NULL REFERENCES ins_policies (id) ON DELETE CASCADE,
    doc_type      VARCHAR(20) NOT NULL,
    file_name     VARCHAR(255) NOT NULL,
    content_type  VARCHAR(150),
    size_bytes    BIGINT NOT NULL,
    storage_key   VARCHAR(500) NOT NULL,
    uploaded_by   UUID,
    uploaded_name VARCHAR(200),
    uploaded_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_docs_type CHECK (doc_type IN ('SCHEDULE','CERTIFICATE','INVOICE','ENDORSEMENT','VALUATION','OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ins_docs_policy ON ins_policy_documents (tenant_id, policy_id);
