-- V1544: CVs are kept in the shared document store instead of on the disk of one server. This file moves nothing: docs/recruiter/CV_STORAGE.md.
--
-- rec_applicants.cv_url holds "store://" and the key of the file in document_store_objects. "local://" is a file that was not moved yet,
-- and a value without "://" is the PDF itself, from the oldest days.
-- rec_cv_moves says for each CV what the move did with it: size, hash, and which files were missing.
--
-- ROLLBACK (only when nothing was moved; the table is the proof of the move):
--   DROP TABLE rec_cv_moves;
--   DELETE FROM flyway_schema_history WHERE version = '1544';

CREATE TABLE rec_cv_moves (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    applicant_id   UUID NOT NULL REFERENCES rec_applicants (id) ON DELETE CASCADE,
    old_reference  VARCHAR(200) NOT NULL,   -- local://..., or "record" for a PDF that was inside the applicant's record
    new_reference  VARCHAR(520),
    size_bytes     BIGINT,
    sha256         VARCHAR(64),
    status         VARCHAR(10) NOT NULL CHECK (status IN ('COPIED', 'MOVED', 'MISSING', 'LEFT')),
    detail         VARCHAR(500),
    old_deleted_at TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_rec_cv_moves UNIQUE (applicant_id, old_reference)
);
CREATE INDEX idx_rec_cv_moves_status ON rec_cv_moves (tenant_id, status);

COMMENT ON COLUMN rec_applicants.cv_url IS 'store://<storage key in document_store_objects>; local://<file> until it is moved; without :// the PDF itself as base64';
