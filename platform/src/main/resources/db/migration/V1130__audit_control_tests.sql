-- V1130: testing of controls in the internal audit control library. A control can be tested many times (a test of design, or of how it
-- operated); each test records the date, who did it, what was found and, optionally, the engagement it belongs to. Tests are a record of work
-- done, so there is no edit or delete: a corrected result is a new test. The control and risk views read the latest test. New table only,
-- nothing existing changes. Re-runnable.

CREATE TABLE IF NOT EXISTS audit_control_tests (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    control_id       UUID         NOT NULL REFERENCES audit_controls (id),
    engagement_id    UUID         REFERENCES audit_engagements (id),
    test_type        VARCHAR(10)  NOT NULL,
    tested_on        DATE         NOT NULL,
    result           VARCHAR(16)  NOT NULL,
    sample_size      INTEGER,
    exceptions_found INTEGER,
    notes            VARCHAR(2000),
    tested_by        UUID,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_audit_control_test_type   CHECK (test_type IN ('DESIGN', 'OPERATING')),
    CONSTRAINT chk_audit_control_test_result CHECK (result IN ('EFFECTIVE', 'PARTLY_EFFECTIVE', 'INEFFECTIVE')),
    CONSTRAINT chk_audit_control_test_sample CHECK (sample_size IS NULL OR sample_size >= 0),
    CONSTRAINT chk_audit_control_test_exceptions CHECK (exceptions_found IS NULL OR (exceptions_found >= 0 AND (sample_size IS NULL OR exceptions_found <= sample_size)))
);
CREATE INDEX IF NOT EXISTS idx_audit_control_tests_control ON audit_control_tests (tenant_id, control_id, tested_on DESC, created_at DESC);
