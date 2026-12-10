-- Audit Practice: the access log also records a download of a whole engagement file. Re-runnable.
ALTER TABLE ap_access_log DROP CONSTRAINT IF EXISTS ap_access_log_entity_type_check;
ALTER TABLE ap_access_log ADD CONSTRAINT ap_access_log_entity_type_check
    CHECK (entity_type IN ('WORKPAPER','INSPECTION_REPORT','TIME_REPORT','ENGAGEMENT_FILE'));
