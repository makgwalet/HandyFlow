-- Candidate portal: an agency invites a candidate to a login where they see their own details,
-- manage what they have agreed to, and follow their applications. The login identity is the shared portal_users table.
CREATE TABLE reca_candidate_portal_grants (
    id                       UUID         PRIMARY KEY,
    tenant_id                UUID         NOT NULL,
    candidate_id             UUID         NOT NULL REFERENCES reca_candidates(id),
    portal_user_id           UUID,
    invite_email             VARCHAR(255) NOT NULL,
    status                   VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    invite_token             VARCHAR(100) UNIQUE,
    invite_token_expires_at  TIMESTAMPTZ,
    invited_by               UUID,
    invited_at               TIMESTAMPTZ  NOT NULL,
    accepted_at              TIMESTAMPTZ,
    revoked_by               UUID,
    revoked_at               TIMESTAMPTZ
);

CREATE INDEX idx_reca_cand_grants_candidate ON reca_candidate_portal_grants (tenant_id, candidate_id);
CREATE INDEX idx_reca_cand_grants_user ON reca_candidate_portal_grants (portal_user_id) WHERE status = 'ACTIVE';
-- One live invite or login per candidate at a time.
CREATE UNIQUE INDEX uq_reca_cand_grants_live ON reca_candidate_portal_grants (tenant_id, candidate_id) WHERE status IN ('PENDING', 'ACTIVE');
