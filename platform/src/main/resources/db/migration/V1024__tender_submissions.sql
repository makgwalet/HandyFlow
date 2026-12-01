-- V1024__tender_submissions.sql
--
-- How and where a tender was actually handed in, and the proof it arrived (audit D8). Marking a tender SUBMITTED only says "we think we did"; a submission
-- record says by what method, to where, when, which package (and its hash), and, once the issuer's acknowledgement is in, the receipt file.
-- Status: SUBMITTED (handed in, no proof yet), RECEIPT_CONFIRMED (receipt file attached), FAILED (did not go through), SUPERSEDED (replaced by a later attempt).
-- The receipt file itself lives in Evidence (source module compliancetender, related entity TenderSubmission); only its id is kept here.
CREATE TABLE tender_submissions (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    tender_id             UUID NOT NULL REFERENCES tenders(id),
    package_id            UUID REFERENCES tender_packages(id),
    package_version_no    INTEGER,
    package_hash          VARCHAR(64),
    method                VARCHAR(30) NOT NULL,
    destination           VARCHAR(300) NOT NULL,
    submitted_at          TIMESTAMPTZ NOT NULL,
    submitted_by          UUID,
    submitted_by_name     VARCHAR(200),
    confirmation_number   VARCHAR(100),
    status                VARCHAR(30) NOT NULL,
    receipt_evidence_id   UUID,
    receipt_confirmed_at  TIMESTAMPTZ,
    receipt_confirmed_by  UUID,
    failure_reason        TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version               BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_tender_submissions_method CHECK (method IN ('PORTAL', 'EMAIL', 'HAND_DELIVERY', 'COURIER', 'OTHER')),
    CONSTRAINT ck_tender_submissions_status CHECK (status IN ('SUBMITTED', 'RECEIPT_CONFIRMED', 'FAILED', 'SUPERSEDED')),
    CONSTRAINT ck_tender_submissions_receipt CHECK (status <> 'RECEIPT_CONFIRMED' OR receipt_evidence_id IS NOT NULL)
);
CREATE INDEX idx_tender_submissions_tender ON tender_submissions(tenant_id, tender_id);
-- one confirmed receipt per tender: a second confirmed submission would be a duplicate bid
CREATE UNIQUE INDEX uq_tender_submissions_confirmed ON tender_submissions(tender_id) WHERE status = 'RECEIPT_CONFIRMED';
