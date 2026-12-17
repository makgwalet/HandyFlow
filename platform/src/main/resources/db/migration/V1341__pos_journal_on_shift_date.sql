-- P3: optionally date a shift's journal on the day the shift closed (South African time). Off by default: no ledger date changes.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS journal_on_shift_date BOOLEAN NOT NULL DEFAULT FALSE;
