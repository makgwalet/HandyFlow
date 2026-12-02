-- Recruitment Agency Phase 6f: candidate filter sets the whole agency can reuse ("Joburg bookkeepers").
CREATE TABLE reca_saved_searches (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    name             VARCHAR(60)  NOT NULL,
    city             VARCHAR(100),
    province         VARCHAR(50),
    notice_period    VARCHAR(30),
    work_auth        VARCHAR(30),
    min_years        INT          CHECK (min_years IS NULL OR (min_years >= 0 AND min_years <= 60)),
    has_cv           BOOLEAN      NOT NULL DEFAULT FALSE,
    skills           VARCHAR(300),
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_reca_saved_searches_name ON reca_saved_searches (tenant_id, lower(name));
