-- Recruitment Agency Phase 8a: assessments of a candidate (skills tests, psychometrics, reference and background checks).
CREATE TABLE reca_assessments (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    candidate_id     UUID         NOT NULL REFERENCES reca_candidates(id),
    requisition_id   UUID         REFERENCES reca_requisitions(id),
    kind             VARCHAR(30)  NOT NULL,
    title            VARCHAR(120) NOT NULL,
    provider         VARCHAR(120),
    assessed_on      DATE         NOT NULL,
    status           VARCHAR(12)  NOT NULL,
    result           VARCHAR(14),
    score            NUMERIC(10,2),
    max_score        NUMERIC(10,2),
    notes            TEXT,
    file_evidence_id UUID,
    file_name        VARCHAR(255),
    recorded_by      UUID,
    recorded_by_name VARCHAR(200),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_reca_assessments_kind CHECK (kind IN ('SKILLS_TEST','PSYCHOMETRIC','REFERENCE_CHECK','QUALIFICATION_CHECK','CRIMINAL_CHECK','CREDIT_CHECK','MEDICAL','OTHER')),
    CONSTRAINT chk_reca_assessments_status CHECK (status IN ('PENDING','COMPLETED')),
    CONSTRAINT chk_reca_assessments_result CHECK (result IS NULL OR result IN ('PASS','FAIL','INCONCLUSIVE')),
    CONSTRAINT chk_reca_assessments_score CHECK (score IS NULL OR (max_score IS NOT NULL AND max_score > 0 AND score >= 0 AND score <= max_score))
);
CREATE INDEX idx_reca_assessments_candidate ON reca_assessments (tenant_id, candidate_id, assessed_on DESC);
