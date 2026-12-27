# Row-level security

The database itself keeps one company's rows from another. It is a second wall behind the tenant filter in each query.
Code: `shared/TenantSession*`, `shared/RlsFindings`. Database: `V1534`, `db/migration/afterMigrate.sql`.

## The four modes

Each module has a mode in `hf_rls_modules`.

| Mode | A connection for one company | A connection with no company |
|---|---|---|
| OFF | everything | everything |
| REPORT (now) | everything; foreign rows are noted | everything; noted |
| ON | its own rows only | everything; noted |
| STRICT | its own rows only | nothing |

What was noted is in `hf_rls_findings`: the kind, the table, and the class and method that asked.
`GET /api/v1/admin/row-level-security` shows modes, coverage and findings.

A finding `OTHER_COMPANY` means rows of another company were read or written on the way. It can be harmless, when a later step in the same query drops
them, but look at each one: in ON those rows are gone.

## Steps to strict

1. **Give the application its own database user.** Run `platform/ops/db/application-role.sql` and set `DB_USER`, `DB_PASSWORD`, `DB_OWNER`, `DB_OWNER_PASSWORD`.
   Until then nothing is protected and nothing is noted, because PostgreSQL never holds a superuser back. The server writes an ERROR line about it every hour.
2. **Watch for seven days** of normal work, with a month end in it if you can: `SELECT * FROM hf_rls_findings ORDER BY last_at DESC`.
3. **Fix the callers** that are listed for wave 1 (see below).
4. **Switch wave 1 on**, one module at a time, as the owner of the tables: `SELECT hf_rls_set_mode('tasks', 'ON');`
   It refuses, and says why, while a finding of the last seven days would break, or while the application still uses the wrong user.
5. **After seven more days** in ON: `SELECT hf_rls_set_mode('tasks', 'STRICT');`
6. Go on with the next wave.

**Undo at once:** `UPDATE hf_rls_modules SET mode = 'OFF' WHERE module = 'tasks';` No restart and no lock.

The waves are in `hf_rls_modules.wave`:

1. Only signed-in people of one company.
2. The same, with money, health or scheduled jobs in it.
3. Also links in emails and web forms.
4. Also customer portals.
5. Works before the company is known, or for several companies by design (sign-in, billing, accountants and auditors, groups of companies, the admin app).

## Rules for code

| Situation | What to write |
|---|---|
| A signed-in person | Nothing. The company comes from the token |
| A scheduled job | `SchedulerLease.run(lease, "module.Class.method", atMost, work)`. It may look across companies until it sets a company in `TenantContext` or uses `TenantSession.company` |
| An event listener or `@Async` method | Nothing, if an argument carries the company (`TenantId`, a parameter `tenantId`, or an event with `tenantId()`) |
| A link or a portal that finds the company | `TenantSession.enter(repo.findByToken(t).orElseThrow(…), Grant::getTenantId)` |
| One step of a job for one company | `TenantSession.company(tenantId, () -> …)` |
| Anything else across companies | `TenantSession.system("name", …)`, and a line in `src/test/resources/security/cross-company-jobs.txt` |

A table that is read to find the company (tokens, grants, users) is marked `door` in `hf_rls_tables`. Without a company it may be read, not written.
A new table with a `tenant_id` needs nothing: it gets its rule after the migration that makes it.

## What it costs

2,000,000 attendance entries of 200 companies, one company with 800,000 of them. The plans are the same as without row-level security.

| Query | Without | STRICT |
|---|---|---|
| One month of one company (28,000 rows, index) | 22.5 ms | 13.0 ms |
| Count of one company (parallel scan) | 128 ms | 126 ms |

The differences are noise. In REPORT and ON a scan of a whole table cannot run in parallel (296 ms for the count).

Two effects on indexes. PostgreSQL uses a condition inside an index only when the comparison is marked as leaking nothing. Comparing a `timestamp` column with a moment is not marked by itself:
the last block of `ops/db/application-role.sql` marks it, and without that block a list of one month reads all months (129 ms in place of 0.05 ms on 800,000 shifts). Run the block again after a restore
on another server or a major upgrade. And a search for the middle of a word (`LIKE '%nkosi%'`) no longer uses a trigram index: 23 ms in place of 5 ms among 120,000 customers. Measurements: `INDEXES_V1535_V1536.md`.

## Scheduled jobs

Every `@Scheduled` method takes a `SchedulerLease`, so with two servers it runs once. `ScheduledJobLeaseTest` fails for one that does not. A method that must run on every
server says so with `@EveryServer("why")`: three do (the live notification streams of the admin app, and the two that report on this page's subject).
A long job keeps its lease for 10 seconds after it ends, so a second server whose clock is a little behind does not run it again.
