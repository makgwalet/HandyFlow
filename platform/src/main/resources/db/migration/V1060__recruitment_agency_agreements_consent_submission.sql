-- Recruitment Agency Phase 1A: client agreements, candidate consent records, and the evidence kept when a candidate is submitted.

CREATE TABLE reca_client_agreements (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID         NOT NULL,
    client_id            UUID         NOT NULL REFERENCES reca_agency_clients(id),
    agreement_type       VARCHAR(30)  NOT NULL
        CHECK (agreement_type IN ('TERMS_OF_BUSINESS', 'RETAINER', 'EXCLUSIVE_MANDATE', 'CONTINGENT_MANDATE')),
    title                VARCHAR(200) NOT NULL,
    status               VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ACTIVE', 'TERMINATED')),
    fee_pct              NUMERIC(5,2) CHECK (fee_pct IS NULL OR (fee_pct >= 0 AND fee_pct <= 100)),
    guarantee_days       INT          CHECK (guarantee_days IS NULL OR guarantee_days >= 0),
    payment_terms_days   INT          CHECK (payment_terms_days IS NULL OR payment_terms_days >= 0),
    is_exclusive         BOOLEAN      NOT NULL DEFAULT false,
    replacement_terms    TEXT,
    valid_from           DATE         NOT NULL,
    valid_to             DATE,
    signed_on            DATE,
    signed_by_name       VARCHAR(200),
    notes                TEXT,
    terminated_at        TIMESTAMPTZ,
    termination_reason   TEXT,
    created_by           UUID,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version              BIGINT       NOT NULL DEFAULT 0,
    CHECK (valid_to IS NULL OR valid_to >= valid_from)
);
CREATE INDEX idx_reca_agreements_client ON reca_client_agreements (tenant_id, client_id);

CREATE TABLE reca_candidate_consents (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID         NOT NULL,
    candidate_id         UUID         NOT NULL REFERENCES reca_candidates(id),
    purpose              VARCHAR(30)  NOT NULL CHECK (purpose IN ('TALENT_DATABASE', 'SUBMISSION_TO_CLIENTS')),
    source               VARCHAR(20)  NOT NULL CHECK (source IN ('WRITTEN', 'EMAIL', 'VERBAL', 'ONLINE')),
    statement_version    VARCHAR(30)  NOT NULL,
    statement_text       TEXT         NOT NULL,
    reference            VARCHAR(300),
    granted_on           DATE         NOT NULL,
    expires_on           DATE         NOT NULL,
    withdrawn_at         TIMESTAMPTZ,
    withdrawn_by         UUID,
    withdrawal_reason    TEXT,
    recorded_by          UUID,
    recorded_by_name     VARCHAR(200),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (expires_on >= granted_on)
);
CREATE INDEX idx_reca_consents_candidate ON reca_candidate_consents (tenant_id, candidate_id);

-- Off by default so nothing that works today stops. An agency switches each check on when its records are in place.
ALTER TABLE reca_agency_profiles ADD COLUMN require_submission_consent BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE reca_agency_profiles ADD COLUMN require_client_agreement   BOOLEAN NOT NULL DEFAULT false;

-- What was in place when the candidate was submitted.
ALTER TABLE reca_placements ADD COLUMN submission_consent_id    UUID;
ALTER TABLE reca_placements ADD COLUMN submission_agreement_id  UUID;
ALTER TABLE reca_placements ADD COLUMN submission_cv_evidence_id UUID;
ALTER TABLE reca_placements ADD COLUMN submitted_by             UUID;
ALTER TABLE reca_placements ADD COLUMN submitted_at             TIMESTAMPTZ;
