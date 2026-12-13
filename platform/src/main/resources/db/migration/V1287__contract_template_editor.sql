-- Who last wrote a contract template's wording, so the same person cannot also record its legal review when someone else could.
ALTER TABLE contract_templates ADD COLUMN IF NOT EXISTS last_edited_by UUID;
