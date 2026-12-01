-- V1027: the client's approval before a client tender is submitted (audit decision 3 of 2026-12-01). Confirm the next free Flyway version before applying.
--
-- The client's authorised representative approves, in the client portal, what is about to be submitted on their behalf. The approval records a fingerprint of
-- exactly what was approved (details, requirements, key personnel and pricing); if any of it changes the approval ends and the client must approve again.
-- Rows are never edited except to mark an approval INVALIDATED, so the table is the history.
ALTER TABLE compliance_portal_grants ADD COLUMN authorised_representative BOOLEAN NOT NULL DEFAULT FALSE;

-- New client tenders need the client's approval. Tenders that already exist keep working as they did until an administrator switches it on.
ALTER TABLE client_tenders ADD COLUMN client_approval_required BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE client_tenders SET client_approval_required = FALSE;

CREATE TABLE client_tender_approvals (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    client_tender_id      UUID NOT NULL REFERENCES client_tenders(id),
    status                VARCHAR(20) NOT NULL,
    subject_version       VARCHAR(64),
    note                  TEXT,
    decided_by_portal_user UUID NOT NULL,
    decided_by_name       VARCHAR(200) NOT NULL,
    decided_by_email      VARCHAR(255) NOT NULL,
    decided_at            TIMESTAMPTZ NOT NULL,
    invalidated_at        TIMESTAMPTZ,
    invalidated_reason    TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version               BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_client_tender_approvals_status CHECK (status IN ('APPROVED', 'REJECTED', 'INVALIDATED'))
);
CREATE INDEX idx_client_tender_approvals_tender ON client_tender_approvals (tenant_id, client_tender_id, decided_at DESC);
