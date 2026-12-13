-- Each saved contract version carries a SHA-256 fingerprint chained to the one before it, so a later change to a saved version shows.
-- Versions written before this have no fingerprint and are skipped by the check (the chain starts at the first one that has one).
ALTER TABLE contract_versions ADD COLUMN prev_hash VARCHAR(64);
ALTER TABLE contract_versions ADD COLUMN content_hash VARCHAR(64);
