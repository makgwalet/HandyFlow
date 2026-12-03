# Recruitment Agency: administration, deployment and operations

## 1. Switching the module on for a tenant

1. The module key is `recruitmentagency` (catalogue row inserted by V1058, price 0: setting a real price is a product decision). A tenant needs an active `tenant_modules` row; the module tile appears on the home page only then.
2. Grant roles the `RECRUITMENTAGENCY_*` authorities (`05-SECURITY-AND-PERMISSIONS.md`). V1057 already granted the new fine-grained permissions to every role that held MANAGE or ADMIN.
3. In the app: Agency settings (name, email, registration numbers, default fee, the two submission checks).

## 2. Configuration checklist

| Item | Where | Why |
|---|---|---|
| `app.frontend.url` | Application config (`@Value("${app.frontend.url:}")`) | Public address of the app. Without it, interview emails, SMS and portal invites go out **without links** (the candidate cannot confirm or decline). Defaults to `http://localhost:5173` in some services, which is wrong for production |
| Mail server | Platform mail settings used by `EmailService` | Invites, reminders, portal invites, notices |
| `sms.enabled` | Application config, default `false` | `true` sends texts through BulkSMS; `false` writes the text to the server log only |
| `sms.bulksms.token-id`, `sms.bulksms.token-secret`, `sms.bulksms.sender-id` (default `HandyFlow`) | Application config | BulkSMS credentials (required when SMS is on) |
| Agency email | Agency settings | Receives candidate applications, interview declines and client feedback emails. Also the reply-to for interview emails |
| PEA registration number | Agency settings | Shown on adverts and warned about when missing |
| Chart of accounts | Accounting | Codes 1100 (receivables), 4000 (revenue), 2100 (VAT output); a linked bank account for payments |
| VAT | Platform `VatRateProvider` | Invoice VAT |
| Scheduler lease | Shared `SchedulerLease` | Needed so two instances do not both run the sweeps |

## 3. Deployment

### Order
1. Apply patches 0319 → 0343 in order (the patches in `/home/claude/out/` were produced in order; **0339 fixes a compile error and must be applied before running `mvn test`**).
2. Back up the database.
3. Deploy the backend. Flyway runs V1057 → V1080 on start.
4. Deploy the frontend (`npm run build`).
5. Start-up job **skill key backfill** fills `skill_keys` in batches of 500 (a few seconds for most agencies). Until it finishes, candidates saved before V1074 do not appear in a *skill* filter (they still appear everywhere else).

### Migrations for this module
V221, V222, V223, V226, V227, V238 (original tables) · V1057 hardening and permissions · V1058 module tile and catalogue (V1059 belongs to another module) · V1060 agreements, consent, submission evidence · V1061 applications · V1062 fee source and credit notes · V1063 candidate portal · V1064 role visibility · V1065 refunds, replacements, documents, erasure · V1066 client profile · V1067 candidate profile · V1068 role brief · V1069 interviews and messages · V1070 saved searches · V1071 interview invites · V1072 temp staffing · V1073 temp invoicing · V1074 skill search keys · V1075 temp premiums · V1076 temp client sign-off · V1077 interview replies · V1078 assessments · V1079 interview results · V1080 client feedback. **Next free: V1081.**

### Rules for new migrations
Never edit an applied migration. Use `ADD COLUMN IF NOT EXISTS` where safe. Add `tenant_id` and an index for the way the table is searched. Match the entity exactly (`ddl-auto: validate` fails start-up otherwise).

### Rollback
Flyway migrations are forward-only. To roll back, restore the pre-deploy backup. Every migration since V1057 only **adds** (tables, columns, rows); none drops or rewrites data. An older application version can often run against the newer schema, because Hibernate `validate` only checks columns it maps, but an insert fails if a new column is `NOT NULL` without a default. Test that in a staging environment before relying on it.

## 4. Scheduled jobs and how to check them

| Job | Schedule | Healthy sign | If it does not run |
|---|---|---|---|
| Guarantee sweep | Daily 06:00 SAST | Placements past their guarantee end become COMPLETED | Check logs for the lease name; check only one instance holds the lease; one tenant failing does not stop others (per-tenant transaction) |
| Interview reminders | Hourly at :05, sends 07:00–20:00 SAST | `reminder_sent_at` set on interviews 2–24 h away that were invited | Mail server; the candidate has no email; invite sent less than 3 hours ago; candidate erased/do-not-contact |
| Skill key backfill | Application start | Log line then no candidates with empty `skill_keys` that have skills | Re-run by restarting; safe to repeat |

## 5. Monitoring and logs

| Watch | Why |
|---|---|
| Accounting posting-problems queue | Invoice, payment, credit note and refund journals that could not be built |
| Mail errors in logs | Invites and notices failing; the record is kept but the candidate was not told |
| 429 on the public endpoints | Rate limiting working or under attack |
| `reca_cv_access_log` volume | Unusual download activity |
| Slow dashboard or reports | Reports compute in memory per request; a very large agency needs the sums done in the database |

## 6. Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| Interview email has no Confirm/Decline button | `app.frontend.url` empty | Set it and redeploy |
| "Send text" says sent but nothing arrives | `sms.enabled=false` (logged only) | Enable and set BulkSMS credentials |
| Skill filter misses known candidates | Backfill not finished or candidate saved before V1074 | Wait for the backfill; restart to re-run |
| Payment does not reach the ledger | No bank account chosen or account codes missing | Posting-problems queue shows the reason; fix accounts and retry |
| Submission refused | Settings require consent or agreement | `07-USER-GUIDE.md` section 10 |
| Client cannot see a role | Role not owned by that client, or the grant is revoked | Check Portal Access |
| Candidate cannot accept invite | Invite expired (7 days), different email, or candidate is do-not-contact | Send a new invite after fixing |
| Start-up fails with a schema validation error | Entity and migration mismatch | Compare with `03-DATA-DICTIONARY.md`; add a new migration |
| Candidate does not appear anywhere | Erased (never listed) | Intended |
| Timesheet will not approve | Disputed by the client, or not submitted | Send back, correct, resubmit |
| Temp invoice has no weeks | Nothing approved and unbilled for that client | Approve weeks first |

## 7. Data maintenance

| Task | How |
|---|---|
| Correct a wrong assessment | Edit it (never delete); who recorded it is kept |
| Correct a wrong feedback entry | Not editable (append-only): add a new entry; the history shows both |
| Bill a week again after a credit note | Raise a new invoice by hand; credit notes do not release weeks |
| Fix a payment recorded to the wrong bank account | Credit/refund path or an Accounting journal; the module has no payment reversal |
| Erase a candidate | Candidates → Erasure requests (or the candidate page) |
| Move a candidate between agencies | Not supported (tenants are separate) |

## 8. Backup and retention (agency policy needed)

The module does not delete anything on a timer. The agency's POPIA policy must define: how long to keep candidate details after consent expires, how long to keep CVs, how long to keep invoices and placement history (tax law), and backup retention. See `06-COMPLIANCE-POPIA-AND-LABOUR-LAW.md` section 6.
