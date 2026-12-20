-- V1425__insurance_claims.sql
-- INS-4: claims as their own workflow (not a note on the policy).

CREATE TABLE IF NOT EXISTS ins_claim_counters (
    tenant_id UUID NOT NULL,
    year      INTEGER NOT NULL,
    last_seq  INTEGER NOT NULL,
    PRIMARY KEY (tenant_id, year)
);

CREATE TABLE IF NOT EXISTS ins_claims (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    claim_number       VARCHAR(30) NOT NULL,
    policy_id          UUID NOT NULL REFERENCES ins_policies (id),
    status             VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    incident_type      VARCHAR(20) NOT NULL,
    incident_date      DATE NOT NULL,
    incident_time      TIME,
    location           VARCHAR(300),
    description        VARCHAR(4000) NOT NULL,
    reporter_name      VARCHAR(200),
    reporter_id        UUID,
    estimated_loss     NUMERIC(15,2),
    notify_by          DATE,
    next_action_on     DATE,
    next_action_note   VARCHAR(300),
    insurer_reference  VARCHAR(100),
    submitted_on       DATE,
    submitted_amount   NUMERIC(15,2),
    assessor_name      VARCHAR(200),
    assessor_contact   VARCHAR(200),
    decision_on        DATE,
    decision_reason    VARCHAR(1000),
    approved_amount    NUMERIC(15,2),
    excess_amount      NUMERIC(15,2),
    settlement_amount  NUMERIC(15,2),
    settled_on         DATE,
    repair_cost        NUMERIC(15,2),
    recovery_amount    NUMERIC(15,2),
    closed_on          DATE,
    closure_notes      VARCHAR(1000),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ins_claim_number UNIQUE (tenant_id, claim_number),
    CONSTRAINT ck_ins_claim_status CHECK (status IN ('DRAFT','REPORTED','UNDER_REVIEW','READY_TO_SUBMIT','SUBMITTED','ACKNOWLEDGED','ASSESSMENT','DECISION_PENDING',
                                                       'APPROVED','PARTIALLY_APPROVED','REJECTED','DISPUTED','SETTLED','CLOSED','WITHDRAWN','REOPENED')),
    CONSTRAINT ck_ins_claim_type CHECK (incident_type IN ('ACCIDENT','THEFT','FIRE','WEATHER','DAMAGE','LIABILITY','LOSS','OTHER')),
    CONSTRAINT ck_ins_claim_money CHECK (COALESCE(estimated_loss,0) >= 0 AND COALESCE(submitted_amount,0) >= 0 AND COALESCE(approved_amount,0) >= 0 AND COALESCE(excess_amount,0) >= 0
                                          AND COALESCE(settlement_amount,0) >= 0 AND COALESCE(repair_cost,0) >= 0 AND COALESCE(recovery_amount,0) >= 0)
);
CREATE INDEX IF NOT EXISTS idx_ins_claims_tenant_status ON ins_claims (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_ins_claims_policy ON ins_claims (tenant_id, policy_id);

CREATE TABLE IF NOT EXISTS ins_claim_assets (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    claim_id     UUID NOT NULL REFERENCES ins_claims (id) ON DELETE CASCADE,
    asset_source VARCHAR(30),
    asset_id     UUID,
    asset_name   VARCHAR(300) NOT NULL,
    description  VARCHAR(500),
    CONSTRAINT ck_ins_claim_assets_link CHECK ((asset_source IS NULL) = (asset_id IS NULL))
);
CREATE INDEX IF NOT EXISTS idx_ins_claim_assets_claim ON ins_claim_assets (tenant_id, claim_id);

CREATE TABLE IF NOT EXISTS ins_claim_events (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    claim_id    UUID NOT NULL REFERENCES ins_claims (id) ON DELETE CASCADE,
    event_type  VARCHAR(20) NOT NULL,
    from_status VARCHAR(20),
    to_status   VARCHAR(20),
    summary     VARCHAR(1000) NOT NULL,
    actor_id    UUID,
    actor_name  VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ins_claim_events_claim ON ins_claim_events (tenant_id, claim_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ins_claim_documents (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    claim_id      UUID NOT NULL REFERENCES ins_claims (id) ON DELETE CASCADE,
    doc_type      VARCHAR(20) NOT NULL,
    file_name     VARCHAR(255) NOT NULL,
    content_type  VARCHAR(150),
    size_bytes    BIGINT NOT NULL,
    storage_key   VARCHAR(500) NOT NULL,
    uploaded_by   UUID,
    uploaded_name VARCHAR(200),
    uploaded_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_claim_docs_type CHECK (doc_type IN ('PHOTO','POLICE_REPORT','STATEMENT','QUOTE','INVOICE','ASSESSOR_REPORT','LETTER','OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ins_claim_docs_claim ON ins_claim_documents (tenant_id, claim_id);
