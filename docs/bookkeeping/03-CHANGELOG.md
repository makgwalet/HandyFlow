# Bookkeeping changelog

## 0476 — reconcile checks and import integrity (BK-1, BK-2; audit B1, B2, B3, B12)

**Import**
- Lines are counted, not just compared. A re-sent or overlapping statement adds only lines the books do not already hold; two real payments with the same text on one day both come in.
- Money in and money out are different lines (the old test ignored direction).
- The same file cannot be imported twice for a bank account: refused with HTTP 409 `DUPLICATE_STATEMENT_FILE`.
- Each accepted file is recorded (`bk_statement_imports`: hash, rows, imported, skipped, who) and each new bank line points at its import.
- File is read as UTF-8.
- Not changed: still CSV only; an import still moves the bank account's balance from its stored balance; no statement opening/closing balance check (audit B13).

**Reconcile to an existing journal line** now refuses (HTTP 409 `RECONCILE_NOT_ALLOWED`, with a plain sentence) unless the entry is POSTED, the line is on this bank account's tied account, the line is not already matched, it is on the right side (debit for money in, credit for money out) and the amounts agree. Bank lines have an optimistic lock, and a database unique index allows one bank line per journal line.

**Migration V1164** (re-runnable). If old data already has a journal line matched to two bank lines, the unique index is skipped with a notice and the service check still protects new matches. To list them:

```sql
SELECT journal_line_id, COUNT(*), array_agg(id)
  FROM bk_bank_transactions
 WHERE journal_line_id IS NOT NULL
 GROUP BY journal_line_id HAVING COUNT(*) > 1;
```

**Checked:** 13 rule tests pass; migration run twice and with a seeded double match on a scratch database; syntax check. **Not run:** Maven build, Spring start-up, Mockito tests, screens. Existing data imported before this patch has no import record, so re-sending an old file is stopped by the line counts, not by the file hash.
