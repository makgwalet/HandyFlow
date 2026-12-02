# Creative: operations runbook

For whoever deploys and supports HandyFlow. Written 2 December 2026 from the code. Nothing here was exercised on a running system.

## 1. Deploying patches 0245 to 0271

1. Take a database backup (it includes client files when the default file storage is used).
2. Apply patches **in order** (they build on each other). Creative patches: 0245 to 0268; role templates 0267 touch identity; 0269 and 0270 are compliance and documents; 0271 is these docs.
3. Check migration numbers: V1024 to V1043 were allocated across patches. If another branch used the same number, renumber before applying and keep order.
4. Run the platform tests ([Test plan](CREATIVE-TEST-PLAN.md), section 5).
5. Start the application. Flyway runs the migrations; JPQL queries are validated at startup. Watch for: a failed migration, "unable to create query", a missing bean.
6. Frontend: build and deploy.
7. Smoke test: sign in as ADMIN, open Creative, create a job, upload a proof, send to a test address, approve, deliver.
8. Existing companies: V1042 creates PRODUCER, FINANCE and CLIENT-SERVICE roles for each company that did not already have them, and assigns them to nobody. V1043 moves untouched seeded roles to the narrower permissions. V1038 and V1043 give new permissions to ADMIN and (for FINANCE) to roles that held MANAGE.

### Rollback

- Migrations are forward-only. Roll back by restoring the backup taken in step 1 and redeploying the previous build.
- New columns and tables are additive; an older build ignores them, but a restored database loses data created since.
- V1043's role move is the only data rewrite on existing roles; it only touches roles still exactly as seeded and unused.

## 2. Settings

| Setting | Default | Notes |
|---|---|---|
| `app.frontend.url` | `https://app.handyflow.co.za` | **Set per environment.** Wrong value sends staging links to production |
| `creative.reminder.unapproved-hours` | 48 | Reminder delay |
| `file-storage.provider` | database | See section 3 |
| `documents.scan.*` | off | Used by the documents module, not Creative (see [Security](CREATIVE-SECURITY-AND-PRIVACY.md), section 4) |
| Multipart limit | 10 MB (platform) | Creative uploads are base64 in JSON, not multipart; confirm the JSON body limit of your server and proxy allows about 70 MB for a 50 MB file (base64 adds a third). Not verified |

## 3. Storage

- **Default**: file bytes in the primary database. Simple, but every backup and replica carries client files, and large video makes it grow quickly.
- **local**: files on server disk. Debugging only.
- **No object store implementation exists.** Before real volume, implement a provider (S3, Azure Blob or similar) behind `FileStorageService` and set `file-storage.provider`.
- Watch: database size, table `stored_files` growth, backup duration.
- Files are never deleted when jobs, assets or links are removed. Plan a clean-up job if storage grows.

## 4. Audit trail events

The audit trail records (action, item type, item id, before, after). Creative events:

`CREATIVE_ASSET_CREATED` `CREATIVE_ASSET_DELETED` `CREATIVE_ASSET_DOWNLOADED` `CREATIVE_ASSET_UPDATED` `CREATIVE_ASSET_VERSION_ADDED` 
`CREATIVE_BRIEF_SAVED` `CREATIVE_CERTIFICATE_ISSUED` `CREATIVE_COST_ADDED` `CREATIVE_COST_DELETED` `CREATIVE_COST_UPDATED` 
`CREATIVE_DELIVERABLE_ADDED` `CREATIVE_DELIVERABLE_DOWNLOADED` `CREATIVE_DELIVERY_CREATED` `CREATIVE_DELIVERY_DOWNLOADED` 
`CREATIVE_DELIVERY_EXTENDED` `CREATIVE_DELIVERY_REVOKED` `CREATIVE_DELIVERY_SENT` `CREATIVE_ENQUIRY_CONVERTED` `CREATIVE_ENQUIRY_CREATED` 
`CREATIVE_ENQUIRY_LOST` `CREATIVE_ENQUIRY_REOPENED` `CREATIVE_ENQUIRY_UPDATED` `CREATIVE_FREELANCER_ADDED` `CREATIVE_FREELANCER_DOCUMENT_ADDED` 
`CREATIVE_FREELANCER_DOCUMENT_DOWNLOADED` `CREATIVE_FREELANCER_DOCUMENT_REMOVED` `CREATIVE_FREELANCER_ENTRY_ADDED` 
`CREATIVE_FREELANCER_ENTRY_APPROVED` `CREATIVE_FREELANCER_ENTRY_DELETED` `CREATIVE_FREELANCER_ENTRY_REOPENED` `CREATIVE_FREELANCER_ENTRY_UPDATED` 
`CREATIVE_FREELANCER_REMOVED` `CREATIVE_FREELANCER_UPDATED` `CREATIVE_JOB_CREATED` `CREATIVE_JOB_DELETED` `CREATIVE_JOB_INVOICED` 
`CREATIVE_JOB_RATE_SET` `CREATIVE_JOB_STATUS_CHANGED` `CREATIVE_JOB_UPDATED` `CREATIVE_MILESTONE_COMPLETED` `CREATIVE_MILESTONE_CREATED` 
`CREATIVE_MILESTONE_DELETED` `CREATIVE_PORTAL_CHANGES_REQUESTED` `CREATIVE_PORTAL_CREATED` `CREATIVE_PORTAL_PROOF_APPROVED` 
`CREATIVE_PORTAL_PROOF_VIEWED` `CREATIVE_PORTAL_REGENERATED` `CREATIVE_PORTAL_REVOKED` `CREATIVE_PORTAL_UPDATED` `CREATIVE_PORTAL_VIEWED` 
`CREATIVE_PROOF_SENT` `CREATIVE_PROOF_UPLOADED` `CREATIVE_QUOTE_CREATED` `CREATIVE_RETAINER_BILLED` `CREATIVE_RETAINER_CREATED` 
`CREATIVE_RETAINER_JOB_LINKED` `CREATIVE_RETAINER_JOB_UNLINKED` `CREATIVE_RETAINER_UPDATED` `CREATIVE_SCOPE_CHANGE_APPROVED` 
`CREATIVE_SCOPE_CHANGE_PROPOSED` `CREATIVE_SCOPE_CHANGE_REJECTED` `CREATIVE_SCOPE_CHANGE_WITHDRAWN` `CREATIVE_TASK_CREATED` `CREATIVE_TASK_DELETED` 
`CREATIVE_TASK_STATUS_CHANGED` `CREATIVE_TEMPLATE_APPLIED` `CREATIVE_TEMPLATE_CREATED` `CREATIVE_TEMPLATE_DELETED` `CREATIVE_TEMPLATE_UPDATED` 
`CREATIVE_TIME_DELETED` `CREATIVE_TIME_LOGGED` `CREATIVE_TIME_UPDATED` 

Item types: CREATIVE_JOB, CREATIVE_PROOF, CREATIVE_DELIVERABLE, CREATIVE_ENQUIRY, CREATIVE_ASSET, CREATIVE_TEMPLATE, CREATIVE_RETAINER, CREATIVE_DELIVERY (some events use the job as the item). Role changes are in the access log, not here.

## 5. Scheduled jobs

| Job | When | Does | Idempotent by |
|---|---|---|---|
| Overdue job alerts | 08:00 Johannesburg | Emails about jobs past due | `overdue_alert_sent_at` |
| Unapproved proof reminders | 09:00 Johannesburg | Reminds approvers of proofs sent more than `creative.reminder.unapproved-hours` ago | `reminder_sent_at` |

Log lines start with `[SCHEDULER]`. Not verified: that scheduling is enabled in your deployment (look for those lines the first morning).

## 6. Monitoring suggestions

| Signal | Why |
|---|---|
| 5xx on `/api/v1/creative/` | Storage or invoicing failures (`CREATIVE_FILE_STORAGE_FAILED`, `CREATIVE_CRM_UNAVAILABLE`) |
| 429 `RATE_LIMITED` on `/approve/` | A client link being hammered |
| 404 spikes on `/approve/` | Token guessing or old links |
| 410 on `/approve/` | Clients using expired links (support load) |
| Database and file store size | Section 3 |
| Mail failures | Proof, delivery and reminder emails |
| Draft invoices and quotes not issued | Finance process (Overview shows months ready to invoice) |

## 7. Troubleshooting

| Symptom | Check |
|---|---|
| Client says the link does not work | 410: expired or withdrawn (extend or make a new one). 404: wrong or truncated token (emails sometimes wrap long URLs). Open the job's Delivery or Client page tab |
| Approval email never arrived | Mail logs; the proof's approver address; spam. Resend from the Proofs tab |
| Links in emails point to production | `app.frontend.url` not set for this environment |
| "Access denied" in a screen | The user's role; token refresh after a role change; [Permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md) |
| Costing shows hours only | User lacks CREATIVE_FINANCE (by design) |
| Cannot create a quote | Job has no linked customer, a quote exists, or the job is closed. Customer missing: `CREATIVE_CUSTOMER_NOT_FOUND` |
| Quote exists but cannot invoice | Quote not ACCEPTED in Invoicing |
| Job stuck in AWAITING_APPROVAL | Look at the proof's approval request in the approvals engine; the client may not have acted |
| Retainer month will not bill | Month not finished, outside the term, or already billed (`CREATIVE_RETAINER_*`) |
| Report says it hit 2 000 jobs | Narrow the period |
| Duplicate-number error on upload | Two uploads at once; retry (the job row is locked, so this should queue) |
| Old proof will not display | Older rows hold base64 in the database; they still read. If broken, check the row's `file_url` and `storage_key` |
| Delivery file refused ("upload again") | A deliverable uploaded before file storage existed; re-upload |
| Startup fails with a JPQL error | A repository query in a recent patch; the message names it. None has been run yet |
| Migration fails | Number clash or a missing prior migration; compare with the list in [Data model](CREATIVE-DATA-MODEL.md), section 3 |
| Starting roles missing | Company already had a role of that name (kept as is), or registered before V1042 and the migration did not run |

## 8. Routine tasks

| Frequency | Task |
|---|---|
| Daily | Check scheduler log lines and mail failures |
| Weekly | Review expiring client links on live jobs; review failed audit writes in the log |
| Monthly | Finance bills retainers for the finished month; review the Overview "months ready to invoice" |
| Quarterly | Review who holds CREATIVE_FINANCE and ADMIN; review storage growth; test a restore |
| On request | Withdraw a client's links; export a job's files and certificates |

## 9. Data requests

- **Export a job**: proofs and deliverables are downloadable per file; certificates per approved proof; Reports CSV for money; no single-click export.
- **Erase**: there is no erase function. Jobs are soft-deleted and stored files remain. Raise it with the platform owner ([Security](CREATIVE-SECURITY-AND-PRIVACY.md), section 6).

## 10. Support contacts and escalation

Fill in for your deployment: first line, platform owner, mail provider, hosting provider, data-protection contact.
