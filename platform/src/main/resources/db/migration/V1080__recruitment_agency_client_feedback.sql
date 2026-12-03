-- Recruitment Agency Phase 8c: what a client said about a candidate put forward to them (entered by the recruiter or by the client in the portal).
CREATE TABLE reca_client_feedback (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    placement_id     UUID          NOT NULL REFERENCES reca_placements(id),
    candidate_id     UUID          NOT NULL REFERENCES reca_candidates(id),
    requisition_id   UUID          NOT NULL REFERENCES reca_requisitions(id),
    client_id        UUID          NOT NULL,
    interview_id     UUID          REFERENCES reca_interviews(id),
    verdict          VARCHAR(10)   NOT NULL,
    rating           SMALLINT,
    comment          VARCHAR(1000),
    given_by_name    VARCHAR(200)  NOT NULL,
    source           VARCHAR(14)   NOT NULL,
    recorded_by_name VARCHAR(200),
    portal_user_id   UUID,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_reca_client_feedback_verdict CHECK (verdict IN ('PROCEED','HOLD','REJECT')),
    CONSTRAINT chk_reca_client_feedback_rating CHECK (rating IS NULL OR rating BETWEEN 1 AND 5),
    CONSTRAINT chk_reca_client_feedback_source CHECK (source IN ('RECRUITER','CLIENT_PORTAL'))
);
CREATE INDEX idx_reca_client_feedback_candidate ON reca_client_feedback (tenant_id, candidate_id, created_at DESC);
CREATE INDEX idx_reca_client_feedback_client ON reca_client_feedback (tenant_id, client_id, created_at DESC);
