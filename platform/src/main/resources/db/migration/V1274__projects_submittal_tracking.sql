-- V1274: submittal and drawing tracking on project documents: spec section, date it is needed by, and who it is waiting on.
ALTER TABLE project_documents ADD COLUMN IF NOT EXISTS spec_section  VARCHAR(60);
ALTER TABLE project_documents ADD COLUMN IF NOT EXISTS due_date      DATE;
ALTER TABLE project_documents ADD COLUMN IF NOT EXISTS ball_in_court VARCHAR(12);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_project_documents_ball') THEN
        ALTER TABLE project_documents ADD CONSTRAINT chk_project_documents_ball
            CHECK (ball_in_court IS NULL OR ball_in_court IN ('CONTRACTOR','DESIGNER','CLIENT','INTERNAL'));
    END IF;
END $$;
