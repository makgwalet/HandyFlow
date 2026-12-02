-- Recruitment Agency Phase 4: refunds paid out, replacement searches, signed agreement copy, candidate erasure requests.

-- Refunds: money paid back to a client after a paid invoice was credited.
ALTER TABLE reca_invoices ADD COLUMN refunded_amount NUMERIC(15,2) NOT NULL DEFAULT 0;

CREATE TABLE reca_refunds (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL,
    invoice_id        UUID          NOT NULL REFERENCES reca_invoices(id),
    amount            NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    refunded_on       DATE          NOT NULL,
    method            VARCHAR(20)   NOT NULL,
    reference         VARCHAR(100),
    bank_account_id   UUID,
    recorded_by       UUID,
    recorded_by_name  VARCHAR(200),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_reca_refunds_invoice ON reca_refunds (tenant_id, invoice_id);

-- Replacement search: a role opened to replace a placement that failed its guarantee.
ALTER TABLE reca_requisitions ADD COLUMN replacement_for_placement_id UUID;
CREATE UNIQUE INDEX uq_reca_requisitions_replacement
    ON reca_requisitions (tenant_id, replacement_for_placement_id) WHERE replacement_for_placement_id IS NOT NULL;

-- Signed copy of a client agreement (kept as evidence).
ALTER TABLE reca_client_agreements ADD COLUMN signed_evidence_id UUID;
ALTER TABLE reca_client_agreements ADD COLUMN signed_file_name   VARCHAR(255);

-- A candidate's request to have their details erased.
CREATE TABLE reca_candidate_erasure_requests (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID         NOT NULL,
    candidate_id       UUID         NOT NULL REFERENCES reca_candidates(id),
    status             VARCHAR(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'COMPLETED', 'REFUSED')),
    requested_by       UUID,
    requested_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reason             TEXT,
    decided_by         UUID,
    decided_by_name    VARCHAR(200),
    decided_at         TIMESTAMPTZ,
    decision_note      TEXT
);
CREATE INDEX idx_reca_erasure_tenant_status ON reca_candidate_erasure_requests (tenant_id, status);
CREATE UNIQUE INDEX uq_reca_erasure_one_pending ON reca_candidate_erasure_requests (tenant_id, candidate_id) WHERE status = 'PENDING';
