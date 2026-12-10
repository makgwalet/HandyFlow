# 18 — Administration and operations

## 1. Turning the modules on

| Step | Firm (`auditpractice`) | Business (`externalaudit`) |
|---|---|---|
| Module | Add `auditpractice` to the tenant (catalogue entry "Auditor Practice", price 0) | Add `externalaudit` (catalogue "External Audit", price 0) |
| Permissions | `AUDITPRACTICE_READ`, `_MANAGE`, `_ADMIN` given to the tenant's roles (V1203 gave them to the ADMIN role) | `EXTERNAL_AUDIT_READ`, `_MANAGE`, `_SHARE`, `_ENGAGEMENT_MANAGE`, `_INVITE` |
| First screen | Auditor Practice → Firm profile | External Audit → Auditors & audit firm |
| Prices | **Not decided.** Do not invent. Owner decision (03) | Same |

Entitlement enforcement is a platform switch. While it is off, requests are not refused and the log prints `ENTITLEMENT-REPORT … module=… would be refused when enforcement is on`. At 13:27 on 2026-12-10 the log showed this for `module=auditor path=/api/v1/auditors`. Before turning enforcement on, make sure every business that uses these routes has `externalaudit` and every firm has `auditpractice`, otherwise they will be refused.

## 2. Configuration

| Setting | Default | Effect |
|---|---|---|
| `auditpractice.alerts.enabled` | `false` | Turns on the daily reminder sweep (07:30 Africa/Johannesburg). Needs working `EmailService`. |
| Platform file storage (`FileStorageService`) | Database | Where evidence files are kept. Moving to an object store is a platform change, not in these modules. |
| Maximum upload | 10 MB | Platform limit |
| Allowed evidence file types | PDF, PNG, JPEG, Word, Excel | `FileSignatureRules.DOCUMENT_TYPES` in `shared` |
| `SchedulerLease` | Platform | Ensures one instance runs a job |

Everything else is data (rows in tables), not configuration. There are no tuning knobs for: grant defaults (90 days, max 366), invite lifetime (7 days), client code lifetime (7 days), confirmation link (30 days default, 1 to 90), wrong-code limit (10 per hour per tenant), access log repeat window (10 minutes), alert repeat (weekly), due-soon (14 days), overdue (60 days after report), retention notice (90 days). They are constants in the `*Rules` classes; changing one is a code change.

## 3. Database

- Migrations: `V1203` to `V1256` for the firm side, `V241`, `V407`, `V412` to `V414`, `V1201` and `V1202` for the business side, `V1214`, `V1220`, `V1237` for module key changes. All are re-runnable. Flyway allows out of order.
- Order of events when a migration was added later than a deployed one: it applies on next start. No manual step.
- Start-up evidence: on 2026-12-10 Flyway applied 1248 to 1256 ("Successfully applied 9 migrations … now at version v1256") and the app started in 123 s.
- **Rollback:** there are no down migrations. To undo a feature, restore from backup or add a new forward migration. Append-only triggers will refuse deletes, including by an administrator; disable a trigger deliberately and record why if a legal erasure is required.
- **Backups, encryption at rest and restore tests are platform matters and were not verified for these tables.** Evidence files are in the database by default, so database backup covers them.

## 4. Routine tasks

| Task | How often | Who | Notes |
|---|---|---|---|
| Review the access log | Monthly | Firm manager | Engagement page and Inspection summary |
| Review active auditor grants and firm links | Quarterly, and at engagement end | Business admin | Revoke what is no longer needed |
| Review security incident register | When one is raised; quarterly otherwise | Firm manager | |
| Check reminder emails are going out | After enabling, then weekly | Platform admin | `ap_alert_log` shows what was sent |
| Check expired grants and links | Quarterly | Business admin | An expired link shows as expired but is not "ended" in the database |
| Methodology review | Per firm policy | Firm quality partner | Publish a new version; older versions stay frozen |
| Retention review | Annually | Firm | The system warns; it deletes nothing |

## 5. Runbooks

### 5.1 The app will not start with "bean name conflicts"
Bean names are global. Rename the new class with the module prefix (`@Service("auditPracticeXxxService")` or `@RestController("auditPracticeXxxController")`). The test `BeanNamesAreUniqueTest` catches this before start-up in the firm module. History: patches 0595 and 0603.

### 5.2 A migration fails
1. Read the Flyway error: the file and line.
2. Migrations are re-runnable. If it failed partway, fix the cause and restart; `IF NOT EXISTS` makes the part that ran harmless.
3. Do not edit an applied migration; add a new version.
4. Locally, test twice on a scratch schema (the build workspace used `psql` with stand-in tables).

### 5.3 A user cannot see the Auditor Practice menu
1. Does the tenant have the module `auditpractice`? (V1237 moved it to its own module.)
2. Does the user's role hold `AUDITPRACTICE_READ`?
3. The menu item sits under the module's section config in `moduleSections.ts` (0634 fixed a missing sidebar entry).
4. An old bookmark `/audit-practice` redirects to `/auditor-practice`.

### 5.4 An auditor cannot get in
See the table in 17 Part 2 §4. To check: `auditor_access_grants` (status, expiry, engagement) and `external_audit_engagements` (status ACTIVE) for that business.

### 5.5 A client link code will not work
- Wrong or used or older than 7 days: make a new one.
- The business may be locked for an hour after 10 wrong codes (HTTP 429). Wait, or inspect `ap_code_attempts`.
- A firm cannot link to its own business.

### 5.6 A confirmation link is "no longer open"
It was answered, revoked, or expired. Every failure gives the same message by design. Make a new link.

### 5.7 Reminder emails are not arriving
Check `auditpractice.alerts.enabled=true`; that the platform's email is configured; that the firm has an active member with FIRM_OWNER, FIRM_ADMINISTRATOR or MANAGING_PARTNER and an email address; that an engagement has an issued report and no recorded assembly (or a retention date within 90 days). A given item is not repeated within a week (`ap_alert_log`).

### 5.8 An export or file download fails
The engagement zip fails whole if any part fails; the log entry was already written. Check application logs for the failing record type. For a stored file, the hash is re-checked on download; a mismatch is refused and means the stored bytes changed. Restore from backup and report it as a security incident.

### 5.9 A security incident at the firm
Record it in Security incidents (firm manager). The register has no deadline and sends nothing. Take advice on whether and when to tell the Information Regulator and affected people (see 20).

### 5.10 A user needs read-only access
Give `AUDITPRACTICE_READ` only. The role label `READ_ONLY_INSPECTOR` does not restrict anything yet.

## 6. Monitoring
Nothing specific is built. Use platform logs. Useful search strings: `ENTITLEMENT-REPORT`, `Auditor portal login`, the alert sweep's per-firm failure line, and HTTP 429 from the wrong-code limiter.

## 7. Release checklist for these modules
1. Apply patches in numeric order with `git am -3` (PowerShell loop in 23 §6).
2. `mvn test` and compare with the expected failures in 19 §3.
3. Start the app and confirm Flyway reached the latest version.
4. Run the manual checks in 19 §5.
5. Take a backup before enabling `auditpractice.alerts.enabled`.
