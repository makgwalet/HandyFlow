-- Recruitment Agency Phase 6d: interviews booked against a candidate on a role, and a plain log of what has been said to a candidate.
CREATE TABLE reca_interviews (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    requisition_id   UUID         NOT NULL REFERENCES reca_requisitions(id),
    candidate_id     UUID         NOT NULL REFERENCES reca_candidates(id),
    round_number     INT          NOT NULL DEFAULT 1 CHECK (round_number BETWEEN 1 AND 10),
    kind             VARCHAR(20)  NOT NULL CHECK (kind IN ('PHONE', 'VIDEO', 'IN_PERSON')),
    scheduled_at     TIMESTAMPTZ  NOT NULL,
    duration_minutes INT          NOT NULL CHECK (duration_minutes BETWEEN 15 AND 480),
    location         VARCHAR(300),
    interviewer      VARCHAR(200),
    status           VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'DONE', 'CANCELLED', 'NO_SHOW')),
    outcome_notes    TEXT,
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version          BIGINT       NOT NULL DEFAULT 0
);
CREATE INDEX idx_reca_interviews_req ON reca_interviews (tenant_id, requisition_id, scheduled_at);
CREATE INDEX idx_reca_interviews_cand ON reca_interviews (tenant_id, candidate_id, scheduled_at DESC);
CREATE INDEX idx_reca_interviews_upcoming ON reca_interviews (tenant_id, scheduled_at) WHERE status = 'SCHEDULED';

-- A short note of each call, email or message to or from a candidate. Added to, never edited. Removed when the candidate is erased.
CREATE TABLE reca_candidate_messages (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    candidate_id     UUID         NOT NULL REFERENCES reca_candidates(id),
    requisition_id   UUID REFERENCES reca_requisitions(id),
    channel          VARCHAR(20)  NOT NULL CHECK (channel IN ('PHONE', 'EMAIL', 'WHATSAPP', 'SMS', 'IN_PERSON', 'OTHER')),
    direction        VARCHAR(10)  NOT NULL CHECK (direction IN ('SENT', 'RECEIVED')),
    summary          TEXT         NOT NULL,
    occurred_at      TIMESTAMPTZ  NOT NULL,
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_reca_candidate_messages_cand ON reca_candidate_messages (tenant_id, candidate_id, occurred_at DESC);
