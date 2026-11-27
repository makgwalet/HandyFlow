-- Filing evidence: for each filing deadline, the eFiling reference, the payment made to SARS, SARS's outcome and the uploaded proof.
CREATE TABLE IF NOT EXISTS pay_sars_evidence (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    deadline_id        UUID NOT NULL REFERENCES pay_deadlines(id),
    pay_client_id      UUID NOT NULL REFERENCES pay_clients(id),
    filing_reference   VARCHAR(60),
    payment_amount     NUMERIC(15,2),
    paid_on            DATE,
    payment_reference  VARCHAR(60),
    outcome            VARCHAR(10) NOT NULL DEFAULT 'NONE',   -- NONE | ACCEPTED | QUERIED | PENALTY
    outcome_note       VARCHAR(500),
    updated_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    version            BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_sars_evidence_outcome CHECK (outcome IN ('NONE','ACCEPTED','QUERIED','PENALTY')),
    CONSTRAINT uq_pay_sars_evidence_deadline UNIQUE (deadline_id)
);
CREATE INDEX IF NOT EXISTS idx_pay_sars_evidence_tenant ON pay_sars_evidence (tenant_id);

CREATE TABLE IF NOT EXISTS pay_sars_evidence_files (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    deadline_id    UUID NOT NULL REFERENCES pay_deadlines(id),
    kind           VARCHAR(16) NOT NULL,                      -- ACKNOWLEDGEMENT | PROOF_OF_PAYMENT | OTHER
    file_name      VARCHAR(255) NOT NULL,
    content_type   VARCHAR(100),
    size_bytes     BIGINT NOT NULL,
    storage_key    VARCHAR(500) NOT NULL,
    uploaded_by    UUID,
    uploaded_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_pay_sars_evidence_files_kind CHECK (kind IN ('ACKNOWLEDGEMENT','PROOF_OF_PAYMENT','OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_pay_sars_evidence_files_deadline ON pay_sars_evidence_files (tenant_id, deadline_id);
