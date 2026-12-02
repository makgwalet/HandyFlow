-- Recruitment Agency Phase 1B: a candidate being considered for a role is its own record, before anything is sent to the client.
CREATE TABLE reca_applications (
    id               UUID PRIMARY KEY,
    tenant_id        UUID        NOT NULL,
    requisition_id   UUID        NOT NULL REFERENCES reca_requisitions(id),
    candidate_id     UUID        NOT NULL REFERENCES reca_candidates(id),
    stage            VARCHAR(20) NOT NULL DEFAULT 'APPLIED'
        CHECK (stage IN ('APPLIED', 'SCREENING', 'SHORTLISTED', 'SUBMITTED', 'REJECTED', 'WITHDRAWN')),
    source           VARCHAR(20),
    screening_score  INT         CHECK (screening_score IS NULL OR (screening_score >= 1 AND screening_score <= 5)),
    screening_notes  TEXT,
    rejection_reason TEXT,
    placement_id     UUID        REFERENCES reca_placements(id),
    created_by       UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          BIGINT      NOT NULL DEFAULT 0,
    UNIQUE (requisition_id, candidate_id)
);
CREATE INDEX idx_reca_applications_req ON reca_applications (tenant_id, requisition_id);
CREATE INDEX idx_reca_applications_cand ON reca_applications (tenant_id, candidate_id);
