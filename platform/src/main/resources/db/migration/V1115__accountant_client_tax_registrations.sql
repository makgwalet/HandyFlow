-- Which SARS returns a client has to file. Before this every client got PAYE and
-- provisional-tax deadlines whether or not they had staff or were provisional taxpayers.
ALTER TABLE acc_clients ADD COLUMN IF NOT EXISTS paye_registered BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE acc_clients ADD COLUMN IF NOT EXISTS provisional_taxpayer BOOLEAN NOT NULL DEFAULT FALSE;

-- Companies, close corporations and trusts are provisional taxpayers by default.
UPDATE acc_clients SET provisional_taxpayer = TRUE WHERE entity_type IN ('PTY_LTD', 'CC', 'TRUST');
-- A client that already has EMP201 deadlines keeps PAYE on, so nothing disappears silently.
UPDATE acc_clients c SET paye_registered = TRUE
 WHERE EXISTS (SELECT 1 FROM acc_tax_deadlines d WHERE d.client_id = c.id AND d.deadline_type = 'EMP201');
