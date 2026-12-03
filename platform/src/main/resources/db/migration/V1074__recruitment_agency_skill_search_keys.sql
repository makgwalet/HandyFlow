-- Recruitment Agency Phase 7c: the pool's skill filter matches whole skills (and their synonyms) instead of any text containing the
-- words, so "Java" no longer finds "JavaScript" and "JS" finds "JavaScript". The keys are worked out by the application on every save
-- and, for candidates saved before this, by a start-up backfill (RecAgencySkillKeyBackfill).
ALTER TABLE reca_candidates ADD COLUMN skills_key TEXT;
