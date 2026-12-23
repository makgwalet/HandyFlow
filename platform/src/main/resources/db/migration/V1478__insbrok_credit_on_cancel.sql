-- Insurance Brokerage: an optional company switch. When on, cancelling a policy also raises a credit note for what is still owing on each of its sent
-- commission invoices (the same credit note a person can raise by hand). Off by default, so nothing changes until an admin turns it on.
ALTER TABLE insbrok_settings ADD COLUMN IF NOT EXISTS credit_on_cancel BOOLEAN NOT NULL DEFAULT FALSE;
