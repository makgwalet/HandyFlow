-- Recruitment Agency Phase 8b: a structured result for an interview that was done.
ALTER TABLE reca_interviews
    ADD COLUMN result_rating           SMALLINT,
    ADD COLUMN result_recommendation   VARCHAR(12),
    ADD COLUMN result_criteria         TEXT,
    ADD COLUMN result_recorded_at      TIMESTAMPTZ,
    ADD COLUMN result_recorded_by_name VARCHAR(200);

ALTER TABLE reca_interviews ADD CONSTRAINT chk_reca_interviews_rating CHECK (result_rating IS NULL OR result_rating BETWEEN 1 AND 5);
ALTER TABLE reca_interviews ADD CONSTRAINT chk_reca_interviews_recommendation CHECK (result_recommendation IS NULL OR result_recommendation IN ('STRONG_YES','YES','MAYBE','NO'));
