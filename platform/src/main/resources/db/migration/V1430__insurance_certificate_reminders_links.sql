-- INS-10: reminders before a contractor certificate ends, and a note of the project or contract it is for.
ALTER TABLE ins_certificates ADD COLUMN IF NOT EXISTS reminder_stage INTEGER;        -- last reminder stage sent (60, 30, 14, 7, 1), null = none yet
ALTER TABLE ins_certificates ADD COLUMN IF NOT EXISTS link_type  VARCHAR(10);        -- PROJECT | CONTRACT | null
ALTER TABLE ins_certificates ADD COLUMN IF NOT EXISTS link_label VARCHAR(200);       -- e.g. "Sandton office fit-out"
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ins_cert_link') THEN
        ALTER TABLE ins_certificates ADD CONSTRAINT ck_ins_cert_link CHECK ((link_type IS NULL AND link_label IS NULL) OR (link_type IN ('PROJECT', 'CONTRACT') AND link_label IS NOT NULL));
    END IF;
END $$;
