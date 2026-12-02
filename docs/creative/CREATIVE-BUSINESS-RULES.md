# Creative: business rules

Every rule here is enforced in code (mostly in pure `Cre*Rules` classes with unit tests). Examples use rand and exclude VAT. Error codes are the `errorCode` field of the JSON error body.

## 1. Job status

| Action | Allowed from | Result |
|---|---|---|
| START | BRIEFING, IN_REVISION | IN_PROGRESS |
| SEND | IN_PROGRESS | AWAITING_APPROVAL |
| REVISE | AWAITING_APPROVAL, APPROVED | IN_REVISION |
| APPROVE | AWAITING_APPROVAL | APPROVED |
| DELIVER | APPROVED | DELIVERED |
| CANCEL | BRIEFING, IN_PROGRESS, AWAITING_APPROVAL, IN_REVISION, APPROVED | CANCELLED |

- DELIVERED, INVOICED and CANCELLED accept no action. An invalid move returns **409 `CREATIVE_INVALID_TRANSITION`**.
- Uploading a proof is allowed in BRIEFING, IN_PROGRESS, AWAITING_APPROVAL, IN_REVISION and APPROVED, and moves the job to AWAITING_APPROVAL.
- A job becomes INVOICED when it is DELIVERED and its whole quote has been invoiced, whichever comes last. This is when the last draft invoice is raised, not when issued or paid.
- A deleted job is invisible: every lookup answers not found.
- Known gap: a client approving or rejecting through an emailed link updates the job without these rules, so a client can still act on a proof of a cancelled job.

## 2. Enquiries and briefs

- Enquiry states: NEW, CONVERTED, LOST. NEW can be edited, converted or marked lost (a reason is required). LOST can be reopened to NEW. CONVERTED is final and keeps the job id.
- Converting creates a job in BRIEFING with customer, contact and message carried over.
- A brief is one record per job. It is **complete** when objectives, target audience and deliverables are non-empty. Incomplete briefs do not block anything.
- Saving a brief replaces it as a whole; an emptied field is cleared.

## 3. Costing (per job)

All amounts exclude VAT. Rounding is to cents, once, at the end.

| Figure | Rule |
|---|---|
| Revenue | The job's quoted amount **plus approved scope changes** |
| Staff cost | Sum over time entries of hours × the entry's rate. An entry with no rate adds hours but no cost |
| Freelancer cost | Sum over **approved** freelancer entries of units × approved rate × approved exchange rate |
| Other costs | Sum of the job's cost lines |
| Total cost | Staff + freelancer + other |
| Margin | Revenue − total cost |
| Margin % | Margin ÷ revenue (empty when there is no revenue) |
| Budget used | Total cost ÷ internal budget (empty when no budget). Exactly on budget is not over budget |

- With no quote, revenue figures are empty, not zero. Cost is still shown.
- Rate on an entry: set when logged from the job's default rate if none is given. Editing without a rate keeps the entry's current rate. Changing the default later never rewrites old entries.
- Time: 0.01 to 24 hours per entry. Billable is a flag for reporting; non-billable hours still cost.
- Time and costs can change until the job is **cancelled or invoiced**; afterwards **409 `CREATIVE_COSTING_CLOSED`**.
- A person without CREATIVE_FINANCE gets the response with money removed (`moneyHidden: true`) and any rate they send is ignored.

**Worked example.** Quote R25 000, approved scope extra R3 000 → revenue R28 000. Staff time R4 000, approved freelancer entries R5 000, other costs R2 000 → total cost R11 000. Margin R17 000, margin 60.7 %. (The tested case without scope extras: 25 000 − 4 000 − 5 000 − 2 000 = 14 000.)

## 4. Freelancers

- One freelancer belongs to one job. Rate type HOURLY or DAILY; currency defaults to ZAR; a currency other than ZAR needs an exchange rate to rand (also a database check).
- An entry: date, hours (hourly, max 24) or days (daily, max 1), description, billable flag. Units must be above zero.
- An entry costs nothing until **approved**. Approval fixes `approved_rate` and `approved_fx` from the freelancer's rate and exchange rate that day. Later rate changes do not alter it.
- An approved entry cannot be changed or deleted until **reopened** (**409 `CREATIVE_FREELANCER_ENTRY_APPROVED`**). Reopening removes it from cost.
- Hourly/daily cannot be swapped once entries exist. A freelancer with entries cannot be removed.
- Documents: up to 20 per freelancer (**409 `CREATIVE_FREELANCER_DOCUMENT_LIMIT`**), PDF or image, same file rules as proofs.
- Changes are refused on a cancelled or invoiced job (`CREATIVE_COSTING_CLOSED`).
- Totals sum unrounded line values and round once.

## 5. Profitability report and overview

- Report: jobs **created** in the period (whole days, South African time, both ends included). Default last 12 months, at most 5 years. Grouped by CLIENT, TYPE or JOB. Cancelled and deleted jobs are excluded. At most 2 000 jobs are read; the report says when it hits the cap.
- Client grouping uses the linked customer; otherwise the typed name ignoring case and spaces.
- Revenue, cost and margin follow section 3, including freelancer cost (shown as "of which freelancers").
- Hours with no rate add no cost and are counted separately so a flattering margin is not hidden. A job with no quote counts cost but no revenue and is counted as "no quote". A negative margin is flagged as a loss. Rows are ordered by revenue.
- Errors: **400 `CREATIVE_REPORT_RANGE`** (reversed or over-long range), **400 `CREATIVE_REPORT_GROUP`** (unknown grouping).
- Overview: figures listed in the user guide, section 13. Last-90-days figures reuse the report.

## 6. Revisions and scope changes

- Every REVISE writes a numbered round (unique per job; the number is taken inside the insert). The allowance comes from the quote. No allowance means no limit. Over the allowance is flagged, not blocked.
- Scope change: PROPOSED → APPROVED, REJECTED or WITHDRAWN, once. Raised and decided only while the job is live (**409 `CREATIVE_SCOPE_CLOSED`**). A second decision gives **409 `CREATIVE_SCOPE_CHANGE_DECIDED`**.
- Approved amounts add to revenue; the Invoicing quote is not changed.

## 7. Retainers

- Fields: customer, title, monthly fee, included hours (optional), overage rate (optional), start date, end date (optional). All amounts exclude VAT.
- Jobs link by hand; only jobs for the **same customer** (**409 `CREATIVE_RETAINER_CUSTOMER_MISMATCH`**); a job is on one retainer at a time (**409 `CREATIVE_RETAINER_JOB_TAKEN`**).
- Hours for a month = time entries on the retainer's jobs with a work date in that month.
- Billing a month: only a **finished** month inside the retainer's term (**409 `CREATIVE_RETAINER_PERIOD_OPEN`** for a month not yet finished; **400 `CREATIVE_RETAINER_PERIOD_OUTSIDE`** outside the term; **400 `CREATIVE_RETAINER_PERIOD_INVALID`** for a bad month). Creates a **draft** invoice: fee line, plus an overage line when hours exceed the allowance **and** a rate is set. VAT is from the company's VAT settings at month end.
- A month is billed once: unique (retainer, month) (**409 `CREATIVE_RETAINER_PERIOD_BILLED`**). Invoice and record are saved in one transaction.
- Hours over the allowance with no rate: shown "no overage rate set", not charged. No included hours: nothing counts as extra.
- No proration, rollover or pause. Fee or hours changes apply to months not yet billed. Time added later to a billed month is not billed. The customer cannot change after creation.

**Worked example.** Fee R10 000, 20 included hours, overage R500/h, November hours 26 → extra 6 × 500 = R3 000; draft invoice lines R10 000 and R3 000.

## 8. Quote and invoice

- Quote: needs a linked customer (**400 `CREATIVE_NO_CUSTOMER`**), one per job (**409 `CREATIVE_QUOTE_EXISTS`**), job not cancelled or invoiced. Created as a DRAFT in Invoicing. The quoted amount follows the quote's subtotal. Included scope, exclusions and revision rounds are stored on the job.
- Invoice: the quote must be ACCEPTED in Invoicing (**409 `CREATIVE_QUOTE_NOT_ACCEPTED`**). Optional percent (a deposit); empty means all that is left. Invoicing still decides what can be billed (**409 `CREATIVE_INVOICE_REJECTED`**).
- Other codes: `CREATIVE_QUOTE_MISSING` (no quote yet), `CREATIVE_NO_QUOTE`, `CREATIVE_QUOTE_REJECTED`, `CREATIVE_CRM_UNAVAILABLE` (503).

## 9. Plan, tasks and templates

- The plan changes only while the job is live (**409 `CREATIVE_PLAN_CLOSED`**).
- A milestone completes only when none of its tasks is open; a finished milestone takes no new tasks and tasks inside it cannot reopen until it is reopened; a milestone with tasks cannot be deleted (**409 `CREATIVE_PLAN_CONFLICT`**).
- Task states: TODO, IN_PROGRESS, DONE (**400 `CREATIVE_BAD_TASK_STATUS`**). Progress is done ÷ all tasks.
- Templates: up to 100 tasks each and 200 per company (**409 `CREATIVE_TEMPLATE_LIMIT`**); a template must have tasks (**400 `CREATIVE_TEMPLATE_EMPTY`**). Applying adds tasks after existing ones, creates milestones by stage name in order of first appearance, a stage's due date is the latest of its tasks, nothing is assigned. Saving from a job needs at least one task and converts due dates to days after the earliest.

## 10. Workload

- Reads tasks not done on live jobs (at most 5 000) and hours logged this week.
- Weeks start Monday; 1 to 8 weeks (default 4) (**400 `CREATIVE_CAPACITY_WEEKS`**); hours per week 1 to 168 (default 40) (**400 `CREATIVE_CAPACITY_HOURS`**).
- A task's estimate lands in its due week. Before today = late; beyond the window = later; no date = no date; no estimate = counted, no hours. Over capacity = any week above the hours per week.

## 11. Files

| Rule | Value |
|---|---|
| Allowed | png, jpg, jpeg, gif, webp, pdf, mp4, m4v, mov, webm |
| Refused | SVG, HTML, programs, anything else by name; contents must match the extension |
| Size | 50 MB per file; 2 MB for a preview image |
| Content type | Worked out from the file name; the sender's value is ignored |
| Serving | `nosniff` and `no-store`; older oddly named files download only |
| Freelancer documents | PDF or image only, 20 per freelancer |
| Checksum | SHA-256 stored at upload; used by the certificate and delivery packages |
| Errors | **400 `CREATIVE_FILE_REJECTED`**, 500 `CREATIVE_FILE_STORAGE_FAILED`, 500 `CREATIVE_FILE_UNREADABLE` |

## 12. Assets, delivery and client links

- Asset versions are immutable (columns not updatable; unique per asset and number). A new version must be the same kind (**400 `CREATIVE_ASSET_KIND_MISMATCH`**). Two uploads at once cannot take the same number (the asset row is locked).
- Delivery packages: up to 50 files (**400 `CREATIVE_DELIVERY_TOO_MANY`**, empty: `CREATIVE_DELIVERY_EMPTY`); link 14 days by default, 1 to 90 (**400 `CREATIVE_DELIVERY_DAYS_INVALID`**); extend counts from now; a withdrawn link cannot be extended (`CREATIVE_DELIVERY_REVOKED`, 409 for staff, 410 for the client); expired answers 410 `CREATIVE_DELIVERY_EXPIRED`; sending needs an email address (`CREATIVE_DELIVERY_NO_EMAIL`).
- Token: 64 characters from 256 random bits. Unknown or wrongly sized token = plain 404.
- Client page: one working link per job; 1 to 365 days, 30 default (**400 `CREATIVE_PORTAL_DAYS`**); regenerate withdraws the old link; expired/withdrawn = 410 (`CREATIVE_PORTAL_EXPIRED` / `_REVOKED`). Approving needs actions switched on (**403 `CREATIVE_PORTAL_ACTIONS_OFF`**), a typed name to approve (`CREATIVE_PORTAL_NAME`) or a reason to ask for changes (`CREATIVE_PORTAL_REASON`). Only a proof waiting on exactly one person can be decided from the page.

## 13. Approval

- Single, sequential or parallel approvers run in the shared approvals engine. Creative stores `approval_request_id` on the proof.
- Only the newest proof version is normally pending; a new upload supersedes the earlier one.
- Certificate: names the approved version and file, size and checksum recorded at upload, and re-hashes the stored file when issued. VERIFIED, WARNING, or not available; a missing checksum is never VERIFIED. Audited as `CREATIVE_CERTIFICATE_ISSUED`.

## 14. Reminders

- Daily 09:00 (Johannesburg): reminder for proofs sent and not approved after `creative.reminder.unapproved-hours` (default 48). Daily 08:00: overdue-job alerts. Both are idempotent (`reminder_sent_at`, `overdue_alert_sent_at`).

## 15. Roles

- Starting roles are copies, applied at most once per company. Rename, clone, delete rules: [Admin guide](CREATIVE-ADMIN-SETUP-GUIDE.md), section 3.

## 16. Error code index

| Code | HTTP | Meaning |
|---|---|---|
| CREATIVE_INVALID_TRANSITION | 409 | Action not allowed from this status |
| CREATIVE_COSTING_CLOSED | 409 | Job cancelled or invoiced; time, costs, freelancers locked |
| CREATIVE_SCOPE_CLOSED / CREATIVE_SCOPE_CHANGE_DECIDED | 409 | Job not live / already decided |
| CREATIVE_PLAN_CLOSED / CREATIVE_PLAN_CONFLICT | 409 | Plan locked / milestone-task rule |
| CREATIVE_QUOTE_EXISTS / _MISSING / _NOT_ACCEPTED | 409 | Quote rules |
| CREATIVE_INVOICE_REJECTED | 409 | Invoicing refused the invoice |
| CREATIVE_RETAINER_* | 400/409 | Retainer rules (section 7) |
| CREATIVE_FREELANCER_* | 400/409 | Freelancer rules (section 4) |
| CREATIVE_DELIVERY_* | 400/409/410 | Delivery rules |
| CREATIVE_PORTAL_* | 400/403/410 | Client page rules |
| CREATIVE_FILE_REJECTED | 400 | File not accepted |
| CREATIVE_FILE_STORAGE_FAILED / _UNREADABLE | 500 | Storage problem |
| CREATIVE_CRM_UNAVAILABLE | 503 | Customer service unavailable |
| CREATIVE_CUSTOMER_NOT_FOUND | 400 | Customer is not one of this company's |
| CREATIVE_REPORT_RANGE / _GROUP | 400 | Report parameters |
| CREATIVE_CAPACITY_WEEKS / _HOURS | 400 | Workload parameters |
| CREATIVE_TEMPLATE_* | 400/409 | Template rules |
| CREATIVE_BAD_JOB_TYPE / CREATIVE_BAD_TASK_STATUS | 400 | Unknown value |
