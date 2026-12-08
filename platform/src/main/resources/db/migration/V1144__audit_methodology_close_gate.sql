-- V1144: optional company switch (gap G15): when on, an engagement that follows a methodology version cannot be closed while any requirement has no recorded outcome.
-- Off unless set, so nothing changes until someone turns it on. Re-runnable.
ALTER TABLE audit_access_settings ADD COLUMN IF NOT EXISTS require_methodology_complete BOOLEAN NOT NULL DEFAULT FALSE;
