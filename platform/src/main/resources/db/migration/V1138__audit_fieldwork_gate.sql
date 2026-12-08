-- V1138: optional company switch (gap G10): when on, workpaper files, sampling plans and findings cannot be added to an engagement still in PLANNING.
-- Off unless set, so nothing changes until someone turns it on. Re-runnable.
ALTER TABLE audit_access_settings ADD COLUMN IF NOT EXISTS require_started BOOLEAN NOT NULL DEFAULT FALSE;
