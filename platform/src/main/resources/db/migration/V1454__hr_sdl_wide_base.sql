-- A company may choose to work SDL on pay plus taxable travel and employer benefits. Off until chosen, so nothing changes for anyone.
ALTER TABLE hr_payroll_settings ADD COLUMN IF NOT EXISTS sdl_wide_base BOOLEAN NOT NULL DEFAULT FALSE;
