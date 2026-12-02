-- Roles can be shown to invited candidates inside the candidate portal. Off by default; the summary is the text candidates see
-- (never the agency's own description, notes, client name or salary).
ALTER TABLE reca_requisitions ADD COLUMN show_to_candidates BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE reca_requisitions ADD COLUMN candidate_summary TEXT;
