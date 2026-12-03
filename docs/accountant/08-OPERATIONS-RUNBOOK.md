# Accountant: operations runbook

For whoever deploys, monitors and supports the module. Every query here uses columns that exist in the migrations; run them on a replica or inside a read-only transaction where you can.

Contents: [1 Deploying](#1-deploying-a-release) · [2 First-time rollout order](#2-rollout-order-for-the-accountant-upgrade) · [3 Switches and defaults](#3-switches-and-what-each-default-means) · [4 Scheduled jobs](#4-scheduled-jobs) · [5 Monitoring](#5-monitoring-and-log-lines-to-know) · [6 Support queries](#6-support-queries) · [7 Troubleshooting](#7-troubleshooting) · [8 Data and backup](#8-data-backup-and-retention) · [9 Rollback](#9-rollback-and-switching-things-off) · [10 Scaling](#10-scaling-and-capacity)

---

## 1. Deploying a release

1. **Back up the database** (section 8).
2. Apply the patches in order (`git am` the series).
3. `cd platform && mvn test-compile`, then `mvn test -Dtest='Accountant*Test,BeanNameClashTest'` at minimum. A failed test is a reason to stop, not to skip.
4. `python3 docs/accountant/tools/generate-reference.py --check` must say **Up to date**. If it does not, the docs are stale: run it without `--check` and commit the result.
5. Start the application. Flyway applies new migrations at startup. Watch for these in the log:
   - `Successfully validated N migrations`
   - `Migrating schema "public" to version "1094 - accountant risk rules"` (and the earlier ones if this is the first time)
   - `Successfully applied N migrations ... now at version v1094`
   - `Started HandyFlowApplication in ... seconds` (the first start after the upgrade took 168 seconds on a development machine; most of that is Spring and Hibernate, not the migrations, which took about 1 second for 14)
6. **Hibernate validates** every entity against the schema at startup. If the app stops with a missing column or table, the migration did not apply; do not edit the entity to hide it.
7. Run the walk-through in [07-USER-GUIDE.md](07-USER-GUIDE.md#9-walk-through-checklist-after-a-release).

The first run logs lines like `trigger "trg_acc_tax_documents_immutable" for relation "acc_tax_documents" does not exist, skipping`. That is expected: the migration drops the trigger if it exists before creating it. Flyway also logs `outOfOrder mode is active ... may not be reproducible` when migrations arrive below the highest applied version; apply migrations in order where you can.

## 2. Rollout order for the accountant upgrade

The upgrade is built so that **deploying changes nothing a user can see until someone decides**. Do the steps in this order; stop after any step.

| Step | Action | Effect |
|---|---|---|
| 1 | Apply patches, start the app | Schema and code are in place. New permissions exist and are already granted to the roles that did the equivalent job. Gates are off. Risk suggestions use the same built-in weights as before |
| 2 | Run `check-permission-split.sql`, `check-role-templates.sql` | Confirms every role holding a legacy permission also holds all its replacements. **Expect no rows** from the first |
| 3 | Review `check-legacy-readiness.sql` with the practice | Decide, per role, whether to move to the narrow templates |
| 4 | Build narrow roles from [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md); move users to them | Real access narrowing happens here, per person, by a person |
| 5 | Run `retire-legacy-permissions.sql` as a **dry run**, review the list, then `-v apply=on` | Removes `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ` from roles that no longer need them. Prints the undo list: **save it** |
| 6 | Name the compliance officer; propose, submit and approve a risk rule set | Replaces the built-in risk weights with approved ones. Until then they are "not approved" |
| 7 | A named tax practitioner approves a `VAT_INVOICE` rule set; confirm VAT registration; switch tax invoices on | Tax invoices become issuable |
| 8 | Same for a `DEADLINES` rule set | Recorded and approved; **the deadline engine does not read it yet** (see open items) |

## 3. Switches and what each default means

| Switch | Where | Default | What the default means |
|---|---|---|---|
| Tax invoices on | `acc_billing_settings.tax_invoices_enabled` | `false` | Fee notes only. Issuing is refused (409 `GATE_CLOSED`) |
| VAT registered | `acc_billing_settings.vat_registered` (+ `confirmation_note`, `confirmed_by`) | `false` | The practice is not assumed to be VAT registered |
| Accountable institution | `acc_fica_settings.accountable_institution` | not confirmed | Shown on the profile screen; switches nothing |
| Compliance officer | `acc_risk_settings.officer_name` | none | Risk rule sets cannot be approved |
| Approved risk rule set | `acc_risk_rule_sets.status = 'APPROVED'` | none | Built-in weights apply, labelled not approved |
| Approved tax rule set | `acc_tax_rule_sets.status = 'APPROVED'` | none | State `TAX_RULES_PENDING_APPROVAL`; the VAT invoice gate stays closed |
| Legacy permissions | `role_permissions` | held by existing roles | Endpoints accept the old or the new permission |
| Module entitlement | `ModuleEntitlementPaths.REPORT_ONLY` | accountant is in it | Not enforced |
| Email base URL | `app.frontend.url` (default `http://localhost:5173`) | development value | **Set it in production**, or links in emails point at localhost |

Change the first five with the screens, not SQL, so the event trail is written.

## 4. Scheduled jobs

All in `Africa/Johannesburg`. A failure for one practice is logged and does not stop the others.

| Time | Job | Class | Failure log line |
|---|---|---|---|
| 05:45 | Recurring service runs | `ServiceScheduleScheduler` | `ServiceScheduleScheduler failed` |
| 05:55 | Needs-attention snapshot | `AttentionSnapshotScheduler` | `AttentionSnapshotScheduler failed`, `Attention snapshot failed for tenant ...` |
| 05:58 | Usage snapshot | `UsageSnapshotScheduler` | `UsageSnapshotScheduler failed`, `Usage snapshot failed for tenant ...` |
| 06:00 | Deadlines: mark overdue, 30/7/1 day reminders | `AccountantScheduler` | `AccountantScheduler: processing deadlines` / `complete` |
| 06:15 | TCS PIN expiry reminders | `AccountantScheduler` | `processing TCS PIN expiry reminders` |
| 06:45 | FICA document expiry reminders | `AccountantScheduler` | `processing FICA document expiry reminders` |
| 07:00 | Mark overdue fee notes | `AccountantScheduler` | `marked N fee notes OVERDUE` |

**There is no lock.** The shared `SchedulerLease` is not used by these jobs. Run **one** instance of the platform, or every reminder email goes out once per instance (the snapshots are upserts and stay correct). See [section 10](#10-scaling-and-capacity).

**Missed runs.** A job that did not run (the app was down at its time) does not catch up. Reminders are tiered (30, 7, 1) and tracked per record, so a missed day is mostly absorbed by the next; a missed snapshot day is simply a gap in the trend line (never back-filled). Restarting the app does not re-run past jobs.

**Run a job by hand.** There is no endpoint for it. Wait for the schedule, or call the public method (for example `AttentionSnapshotService.captureAll(today)` or `UsageService.captureAll(today)`) from a temporary test or a one-off runner. For the two snapshot jobs the only effect is to write or replace today's row.

## 5. Monitoring and log lines to know

| Log line | Level | Meaning | Action |
|---|---|---|---|
| `[Accountant] Client month REOPENED client=... by=... reason=...` | WARN | A closed client month was reopened | Normal if expected; review reasons periodically |
| `[Accountant] Year ... returned to OPEN from ... by ...: reason` | WARN | A financial year was reopened | Same |
| `[Accountant] Year signed off by the person who prepared it; nobody else holds ...` | WARN | One-person sign-off | Expected in a one-person practice; otherwise a role gap |
| `Workpaper file=... by the person who prepared it, no other eligible person; reason recorded` | WARN | Same, for a workpaper | Same |
| `Not posted: <reason> tenant=... key=...` | WARN | A ledger posting was skipped and queued | Open the Accounting posting-problems queue |
| `Failed to post revenue journal for feeNote=...` / `... payment journal ...` | ERROR | A posting threw | Check the queue row's reason |
| `Fee Note PDF generation failed for FN-...` | ERROR | PDF failed | Check the stack trace |
| `Document request created for client=... but no contact email on file` | WARN | The client was not emailed | Add an email to the client |
| `Could not look up firm email for tenant=...` | WARN | A reminder had no recipient | Set the practice contact email |
| `Bulk deadline generation failed for client=...` | ERROR | One client failed during "generate for all" | Fix the client's data; others continued |
| `...Snapshot failed for tenant ...` | ERROR | One practice's snapshot failed | Check that practice's data |
| `TOKEN-ENTITLEMENT-REPORT ...` | WARN | Platform entitlement report, enforcement off | Not an accountant fault |

Useful health signals to alert on: any ERROR from `za.co.handyflow.platform.accountant`; **no** `AccountantScheduler: processing deadlines` line by 06:05; rows in `acc_posting_failures` with `status = 'OPEN'` older than a day.

## 6. Support queries

Replace `:t` with the practice's tenant id.

**Postings that did not happen**

```sql
SELECT summary, reason, attempts, first_failed_at, last_failed_at
  FROM acc_posting_failures
 WHERE tenant_id = :t AND status = 'OPEN'
 ORDER BY first_failed_at;
```

**Did the daily snapshots run?** (one row per day per practice)

```sql
SELECT snapshot_date FROM acc_attention_snapshots WHERE tenant_id = :t ORDER BY snapshot_date DESC LIMIT 10;
SELECT snapshot_date, active_clients, staff_users, portal_users, storage_bytes
  FROM acc_usage_snapshots WHERE tenant_id = :t ORDER BY snapshot_date DESC LIMIT 10;
```

**Which gates are open for a practice?**

```sql
SELECT vat_registered, tax_invoices_enabled, confirmed_by, confirmed_at FROM acc_billing_settings WHERE tenant_id = :t;
SELECT accountable_institution, confirmed_by, confirmed_at FROM acc_fica_settings WHERE tenant_id = :t;
SELECT officer_name, officer_user_id, named_at FROM acc_risk_settings WHERE tenant_id = :t;
SELECT rule_key, version, status, effective_from, reviewer_name, approved_on FROM acc_tax_rule_sets WHERE tenant_id = :t ORDER BY rule_key, version;
SELECT version, status, effective_from, officer_name, approved_on FROM acc_risk_rule_sets WHERE tenant_id = :t ORDER BY version;
```

**Who holds a permission?**

```sql
SELECT r.name AS role, p.name AS permission
  FROM roles r JOIN role_permissions rp ON rp.role_id = r.id JOIN permissions p ON p.id = rp.permission_id
 WHERE p.name = 'ACCOUNTANT_SIGNOFF' ORDER BY r.name;
```

**A client's lifecycle history**

```sql
SELECT changed_at, from_stage, to_stage, reason, overridden, blockers, changed_by
  FROM acc_client_lifecycle_events
 WHERE tenant_id = :t AND client_id = :c ORDER BY changed_at DESC;
```

**Recorded risk assessments and the rules they used**

```sql
SELECT recorded_at, score, suggested, rating_then, rule_version, rules_approved
  FROM acc_risk_assessments WHERE tenant_id = :t AND client_id = :c ORDER BY recorded_at DESC;
```

**Stuck document requests with no email** are visible as WARN lines in the log (section 5), not in a table.

## 7. Troubleshooting

| Symptom | Likely cause | What to do |
|---|---|---|
| App will not start: `ConflictingBeanDefinitionException ... branchService` (or `usageService`) | Two beans share a name | Fixed in patch 0379. `BeanNameClashTest` now catches it. For a new class, give it an explicit name |
| App will not start: Hibernate says a table or column is missing | A migration did not apply, or an entity changed without a migration | Look at the Flyway lines above the error; never relax `ddl-auto: validate` |
| Compile error: `ResourceNotFoundException cannot be applied to given types` | It takes two arguments: `(resourceName, identifier)` | Fix the call |
| User sees 403 `CLIENT_NOT_ASSIGNED` | Not assigned and no `ACCOUNTANT_ALL_CLIENTS` | Assign the user, or grant the permission |
| User sees "Not shown" instead of money | No `ACCOUNTANT_FINANCE_READ` | Grant it (or the old read permission while it still exists) |
| User cannot post their own journal | Segregation of duties (`SAME_PERSON`) | Another person with `ACCOUNTANT_JOURNAL_POST` posts it |
| A fee note shows "Not posted to ledger" | A posting problem is open | Query the failures (section 6); usually a missing chart account or a bank account not linked to the ledger; fix, then retry from the Accounting queue |
| Reminder emails not arriving | No practice contact email; email provider; job did not run | `Could not look up firm email` in the log; check section 5 signals |
| Reminder emails arrive twice | More than one platform instance | Run one instance or add `SchedulerLease` |
| Trends are empty | No snapshots yet, or the job failed | Snapshots start the day after deployment and are never back-filled; check section 6 |
| Cannot switch on tax invoices | A gate item is missing | The refusal lists exactly which (VAT registered, valid VAT number, approved `VAT_INVOICE` rules) |
| Cannot approve a risk rule set | No compliance officer named, or the approver is the proposer or not the named officer's user | Name the officer; use a different person |
| Cannot delete a client | Recorded risk assessments cannot be deleted, and the database trigger blocks the cascade | Close or soft-delete the client |
| Cannot reopen a client month | Financial year is signed off, or the reason is under 10 characters | Reopen the year first (partner) |
| Frontend: Usage (or another screen) will not load, console shows an import error | A type was imported as a value (Vite 8) | `import { type X }` |
| 11 frontend component tests fail with "document is not defined" | Pre-existing test environment problem | See [10-TESTING.md](10-TESTING.md#6-known-issues) |
| A signed-off year takes no more journals | By design | A partner reopens the year with a reason |

## 8. Data, backup and retention

- **Back up before every release** with `pg_dump`. The accountant tables are ordinary tables in the one database; there is nothing special to back up separately except the **document store** (workpaper, FICA and portal files). The development database stores documents in the database (`provider=database`, 20 MB maximum per file). If production uses another provider, back that up too.
- **Append-only data**: `acc_risk_assessments`, `acc_tax_documents`, `acc_tax_document_lines` and every `*_events` table. Do not truncate, delete or "tidy" them. A restore must bring them back together with the rows they point to.
- **Retention is a practice decision, not yet configured.** Nothing deletes PEP data, risk profiles, FICA documents, workpapers or tax documents automatically. The Financial Intelligence Centre Act, tax law and POPIA each set retention periods; see [09-COMPLIANCE-AND-DATA-PROTECTION.md](09-COMPLIANCE-AND-DATA-PROTECTION.md). Until a retention rule is agreed, keep everything.
- **The legacy retirement script prints an undo list.** Save the output of the `-v apply=on` run somewhere safe; it is the only record of what was removed from which role.
- **Restoring one practice** is not supported by a tool. Restore a full copy to a scratch database and copy rows for the tenant, keeping parent rows before children (clients first) and the append-only tables intact.

## 9. Rollback and switching things off

Migrations are forward-only. To undo an effect, switch it off; do not drop the tables.

| To undo | Do this |
|---|---|
| A bad code release | Redeploy the previous build. The V1081 to V1094 tables stay; older code ignores them. Entities do not reference them, so Hibernate validation still passes |
| Tax invoices | Switch off on **Records > Tax rules** (or set `tax_invoices_enabled = false`). Issued documents remain, immutable |
| An approved risk rule set that turns out wrong | Propose and approve a new version with the corrected weights and a later effective date. **Do not edit or delete the old one**; old assessments must stay explainable |
| An approved tax rule set that turns out wrong | Same: a new version |
| Legacy permissions removed too early | Re-grant `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ` to the roles on the saved undo list |
| A wrong client move in the lifecycle | Move it again with a reason; the history keeps both |
| A wrong close of a client month | Reopen it with a reason |

## 10. Scaling and capacity

- **One instance.** The scheduled jobs have no lock. To run more than one instance, wrap each job body in `SchedulerLease.runExclusively("accountant-...", Duration, task)` first, the way the projects and CRM jobs do.
- **Per-tenant loops.** The snapshot and usage jobs loop over every practice with Accountant data in one pass. A very slow practice delays the rest; each practice is isolated for failures, not for time.
- **Heavy endpoints**: the attention, workload, usage and group overview endpoints run aggregate SQL across all of a practice's clients. They have not been load tested. At large client counts, check the query plans first.
- **Storage** grows with documents. The usage report shows documents stored and bytes, daily, per practice, so growth can be watched without a separate tool.
