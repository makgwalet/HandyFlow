-- Audit Practice: the taxonomy element a statement line is reported under when the firm prepares a filing input sheet. The firm copies the element name from the filing taxonomy; none is supplied here. Re-runnable.
ALTER TABLE ap_fs_lines ADD COLUMN IF NOT EXISTS tag_element VARCHAR(200);
