# CRM: operations runbook

For whoever deploys, monitors or supports the CRM. Everything here was read from the code and the migrations. SQL in this document and in [`check-crm-health.sql`](check-crm-health.sql) is **read-only**; it was run against a stand-in schema with the CRM's column names, not against a production database. If a query fails on a real database, the column name has moved and the migrations are the authority.

## What runs where

| Piece | Runs in | Notes |
|---|---|---|
| API | The Spring Boot application | `/api/v1/crm/**` behind the module guard; `/api/v1/public/crm/leads` public |
| Scheduled jobs | The same application | Seven daily jobs at fixed times. Each takes a database lease so only one server runs it |
| Webhook worker | The same application | One daemon thread named `crm-webhook-outbox`, woken after a commit and every 15 seconds |
| Import worker | The same application | The `crmTaskExecutor` pool: 2 to 4 threads, queue of 20, threads named `crm-async-` |
| Database | PostgreSQL | Needs the `pg_trgm` extension for the search indexes; works without it |
| Front end | Static files, route `/customers/:section?` | Reads the API only |

## Settings

| Setting | Default | What it does |
|---|---|---|
| `handyflow.crm.webhook-sync-ms` | `15000` | How often the webhook worker looks for due messages (ms) |
| `handyflow.crm.webhook-initial-ms` | `45000` | Delay before the first look after start-up (ms) |
| `app.crm.encrypt-webhook-secrets` | off | When `true`, at start-up encrypts any webhook signing secret still stored as plain text, across all accounts. Safe to run twice. **Switch it off again afterwards** |
| `app.frontend.url` | `http://localhost:5173` | The site address used for the buttons in CRM emails (import summary, retention review, follow-up reminders). **If it is left at the default in production, every CRM email links to localhost** |
| `app.security.encryption.key` | none | The 32-byte (base64) key that encrypts webhook secrets and other protected fields. **Changing it makes existing encrypted values unreadable.** Never rotate it without a migration plan |

The scheduled times are fixed in the code (Africa/Johannesburg) and are not settings.

## Deploying

1. **Take a backup** the usual way. The CRM migrations only add; none removes data.
2. **Check the next free migration number** before adding one (the highest CRM migration is V1023; the application as a whole is further on). Flyway never runs a changed file again, so a fix to a shipped migration is always a new migration.
3. **Start the application.** Hibernate validates every entity column against the database at start-up. A mismatch (a `CHAR` column under a `String` field, for instance) stops the application with the column named. Fix it with a new migration.
4. **First start after V1022**: if the database does not allow `CREATE EXTENSION pg_trgm`, the migration prints a notice and skips the trigram indexes. Search still works, more slowly on large lists. Nothing to do unless search is slow.
5. **First start after V1021**: existing webhook secrets are still plain. To encrypt them, set `app.crm.encrypt-webhook-secrets=true`, start once, check the log, set it back. Or rotate each webhook's secret (rotation stores the new one encrypted, and the receiver must be updated).
6. **Smoke test.** Sign in, open **Customers**, open the **Dashboard**, create and delete a test lead. If the account has webhooks, send a test message.

### After upgrading from before V1018

The permission split removed five tools from roles that held only `CUSTOMER_UPDATE`. Run [`check-crm-permissions.sql`](check-crm-permissions.sql) and look at query 2, then tell the people affected before they discover a missing screen. See [05](05-PERMISSIONS-AND-ACCESS.md#how-the-permissions-came-to-be).

## The scheduled jobs

All times Africa/Johannesburg. Leases are in `scheduler_locks`; `locked_until` in the past means free.

| Time | Job | Lease | What to look for in the log |
|---|---|---|---|
| 02:00 | Inactivity sweep | `crm-inactivity-sweep` | "Inactivity check starting", "Marked N customers INACTIVE for tenant=" |
| 03:00 | Retention review | `crm-retention-review` | "Retention review starting", "complete — N records flagged for review" |
| 03:30 | Consent expiry reminders | `crm-consent-expiry-reminders` | Reminders 30 days before a retention date |
| 06:15 | Scheduled report emails | `crm-report-digest` | Which schedules were sent |
| 06:45 | Journey steps | `crm-journey-sweep` | Steps run per campaign |
| 07:00 | Follow-up reminders | `crm-followup-reminders` | "Follow-up reminder sweep complete — N follow-ups reminded" |
| 07:30 | Task escalation | `crm-task-escalation` | "Task escalation sweep complete — N tasks escalated" |

**Properties of every job.** Each loops over the accounts found in the `customers` table and handles each in its own transaction; one account failing logs `[CRM] ... failed for tenant=` and the loop continues. If the lease bean is missing (a misconfigured test, not production) the job simply runs on every server. A server that dies mid-run frees its lease when the job's maximum hold (30 or 60 minutes) passes.

**Running a job by hand.** Each scheduler has a public `...Now()` method that skips the lease (`markInactiveCustomersNow`, `reviewExpiredRetentionRecordsNow`, `sendDueRemindersNow`, `sweepNow`). There is no endpoint for them; they are for tests and for a developer with a console.

**The webhook worker** is not a daily job. It claims up to 20 due messages at a time with `FOR UPDATE SKIP LOCKED`, pushes their next attempt two minutes ahead as a lease, sends, and records the result. A restart loses nothing: messages live in `crm_webhook_outbox`.

## Logs

Every CRM log line starts with `[CRM]`; POPIA actions also carry `[POPIA]`. Useful ones:

| Line contains | Meaning |
|---|---|
| `[CRM] Customer erased id=... by=...` (`[CRM][POPIA]`) | An erasure ran. The only trace of who ran it besides the audit log |
| `Webhook worker failed` | The worker's pass threw; it never throws out of the scheduler, so look just before for the cause |
| `Webhook message ... could not be handled` | One message failed unexpectedly; the others continued |
| `Webhooks for ... could not be queued` | A change was saved but its webhook message could not be written. The change stands |
| `Workflows for ... could not run` | A workflow failed after the change committed. The change stands |
| `Could not record web-form consent` | A lead came in with the marketing box ticked but its consent record failed. The lead is kept |
| `Retention review failed for tenant=` | One account could not be reviewed; others were |
| `[CRM] Import row N failed` | A row failed after validation (a database problem, not a bad value) |

## Support queries

[`check-crm-health.sql`](check-crm-health.sql) has twelve read-only queries. Each is commented. The ones used most:

| Question | Query |
|---|---|
| Are webhook messages building up? | 1 and 2 |
| Which webhooks are suspended? | 3 |
| Are secrets still plain text? | 4 |
| Is an import stuck? | 5 |
| Is a job's lease held? | 6 |
| Who needs a retention decision? | 7 |
| Which follow-ups have nobody to remind? | 8 |
| Leads waiting for an owner? | 10 |

## Troubleshooting

### Webhooks

| Symptom | Check | Fix |
|---|---|---|
| Nothing arrives | Is the webhook active and not suspended (query 3)? Is a message in the outbox (query 1)? | If suspended, fix the receiver, open the webhook and save it |
| Messages sit in `PENDING` | Is the worker running? Look for "Webhook worker" in the log. Is the webhook's `suspended_at` set or `active` false? A message for a switched-off webhook waits, and after 30 days is marked given up with "Not sent: the webhook was turned off or suspended" | Switch it on, or accept the loss |
| `DEAD` with "The address points inside a private network" | The address resolves to a private, loopback or link-local IP | Use a public address. This is deliberate and cannot be switched off |
| `DEAD` with "The address redirected (301)" | Redirects are never followed | Give the final address |
| `DEAD` with "did not answer within 5 seconds" | The receiver is slow | Make it answer quickly (acknowledge, then process) |
| Receiver rejects the signature | Signing with the wrong secret, or checking the wrong header | See [15](15-INTEGRATIONS-GUIDE.md#verifying-a-message). Rotating the secret makes the old one stop at once |
| A message was received twice | At-least-once delivery; a retry after a slow success | Receivers must treat `X-HandyFlow-Delivery` as an idempotency key |

### Lead capture

| Symptom | Check | Fix |
|---|---|---|
| 401 "A valid API key is required" | Header spelled `X-Crm-Key`? Key revoked? Whitespace? | Make a new key; keys cannot be viewed again |
| 403 "CRM is not active for this account" | The account lost the CRM module | Restore the module |
| 429 | The per-IP limit of 60 a minute | Slow the form; see the proxy note below |
| Answer `IGNORED` | The robot-trap field `website` was filled in, usually by a form builder that fills every field | Remove or empty the field |
| Answer `ATTACHED` | The email is already a customer | Expected; the enquiry is on that customer's timeline |
| Many leads blocked from one office | Limits are per client IP; behind a shared proxy every visitor looks like one IP | See the **CLIENT IP CAVEAT** in `RateLimitFilter` before putting the API behind a proxy |

### Import

| Symptom | Check | Fix |
|---|---|---|
| Stays `PENDING` | Is the pool saturated? 4 threads and a queue of 20 | Wait; a 21st concurrent request is refused |
| Stays `PROCESSING` after a restart | The job died with the server | Query 5; run the file again after removing rows already created. The job does not resume |
| "The first row must be a header with a 'name' column" | | Fix the file |
| Rows skipped as "Potential duplicate" | The similar-name test (0.92) | Import those rows by hand, or rename |

### Search and speed

- A "contains" search on a very large list is slow without the trigram indexes. Check the extension: `SELECT * FROM pg_extension WHERE extname = 'pg_trgm';`.
- "Select everything that matches" is capped at 2,000; the funnel, segments and duplicates read every active customer of the account into memory. The segment code has a scale test (`CrmSegmentScaleWiringTest`, `DuplicateScaleTest`), but only up to the sizes it uses; watch accounts above a few tens of thousands of customers.

### Email

- CRM mail goes through the shared `EmailService` and `notifications`. If emails do not arrive, check those first; the CRM only builds the message.
- Links in CRM emails come from `app.frontend.url` (see Settings).

## Data fixes

These are things support sometimes does by hand. **Take a backup first and prefer the application's own function when there is one.**

| Need | Use | Not |
|---|---|---|
| Restore a deleted customer | The **Deleted** tab or `POST /customers/{id}/restore` | Clearing `deleted_at` in SQL (skips the email check and the timeline entry) |
| Stop a stuck webhook | Open and save it (clears the suspension) | Setting `suspended_at` to null |
| Resend a given-up message | The failed-messages list, **Resend** | Setting `status = 'PENDING'` in SQL |
| Remove a person's data | The erase function | Deleting rows (invoices would lose their customer) |
| Move a customer to another account | Not supported | |

## Backup, restore and retention of data

- CRM data is ordinary rows; the platform's database backup covers it.
- After a restore to an earlier point, check the outbox: messages already sent may be sent again (receivers should de-duplicate on `X-HandyFlow-Delivery`), and messages written after the point are gone.
- A restore also reverts erasures. If an erasure was done after the backup, **it must be done again after the restore**, or erased personal data returns. Keep the erasure dates from query 11 in `check-crm-health.sql` with the backup log.

## Rolling back

Migrations only add; code can be rolled back without undoing them. The exceptions to keep in mind:

- After V1021, secrets may be stored encrypted; an older build cannot read them and webhooks would fail to sign. Roll forward instead.
- After V1018 an older build would still check `CUSTOMER_UPDATE` for tools that now need a new permission, which is more permissive; the data is unchanged.
- V1020 added `customers.anonymised_at`; an older build ignores it and could show an erased customer as an ordinary deleted one (it would then offer a restore).
