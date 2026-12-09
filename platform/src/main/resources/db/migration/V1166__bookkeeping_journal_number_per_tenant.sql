-- Bookkeeping audit (unverified item): journal numbers come from a per-tenant sequence, but the unique index covered
-- the number alone, so a second business reaching JE-00001 would have been refused. Unique per business instead.
DROP INDEX IF EXISTS uq_bk_journal_entries_number;
CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_journal_entries_tenant_number ON bk_journal_entries (tenant_id, entry_number);
