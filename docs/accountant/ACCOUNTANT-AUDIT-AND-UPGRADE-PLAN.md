# Accountant module: verified baseline and upgrade plan

Written 2026-12-03 against the repository (not the earlier source snapshot). It turns the product plan into what is already built, what is missing, and the order to build it. Findings marked **verified** were read in the code; **not checked** means no one has looked yet.

## 1. What the code does today (verified)

| Area | State |
|---|---|
| Size | 7 controllers, 23 classes in `application/internal` (about 5,300 lines with the controllers), 17 model classes, 17 repositories, 4 migrations (V58, V160, V283, V395) plus V1081 below |
| Permissions | `ACCOUNTANT_READ` (35 endpoints), `ACCOUNTANT_WRITE` (47), `ACCOUNTANT_ASSIGN` (2), `ACCOUNTANT_SIGNOFF` (2 before this patch), `PORTAL_USER` (2), plus `ACCOUNTANT_ALL_CLIENTS` |
| Client access | Done: anyone without `ACCOUNTANT_ALL_CLIENTS` sees only clients they are assigned to, enforced by a request filter on every `/clients/{id}/...` URL and in the services (V395). This already covers workpapers |
| Financial year | Done: OPEN, PREPARED, REVIEWED, SIGNED_OFF. Reviewer cannot be the preparer; sign-off by the preparer is allowed only when nobody else holds the sign-off permission, and is logged; reopen needs a reason (10 to 500 characters); a signed-off year takes no journals |
| Journals | Debits must equal credits; closed or locked period refused; the preparer cannot post their own journal |
| Fee-note and payment journals | Already posted once per event with an idempotency key (`postOnceOrRecord`, finance patches F3/F4) and failures are queued in Accounting. **The earlier plan said these were log-only: that is out of date.** One gap remains: if the chart of accounts lacks the receivable, revenue or VAT account, the posting is skipped with a log line and nothing is queued (section 3, item 2) |
| Fee notes | PDF is labelled FEE NOTE and not relabelled as a tax invoice (the code says so); there is no separate tax-invoice document |
| Tax deadlines | Types VAT201, EMP201, EMP501, ITR14, ITR12, IRP6_P1 to P3, CIPC_RETURN; weekend and public-holiday adjustment for EMP201. Deadlines are recorded and reminded; nothing is submitted to SARS. Rule correctness **not checked** against current SARS rules |
| Client portal | Separate login, access grants, fee notes, FICA documents, requests, deadlines. The portal deadline lookup filters by client only and relies on the access check before it (documented in the code); making the repository tenant-scoped itself is still open (section 3, item 4) |
| Workpapers | Folders, versioned files, review statuses, audit log, soft delete and restore. Before this patch: no separation of duties, anyone with WRITE could sign off or reopen, and a signed-off file could be deleted or superseded |
| Tests | Rules tests for client access, engagement rules, practice services and the compliance signal. No service or controller tests for workpapers, fee notes or the portal before this patch |

## 2. Delivered in this patch (0347): review controls on workpaper files

| Rule | How it works |
|---|---|
| Preparer cannot review | The person who prepared a file cannot mark it reviewed (403 `SEGREGATION_OF_DUTIES`) |
| Preparer cannot sign off | Same for sign-off |
| One-person practice | If nobody else holds the needed permission (WRITE for review, SIGNOFF for sign-off) the same person may do it **with a written reason** (10 to 300 characters); the audit log records "same person, no one else available" and the server log warns |
| Sign-off permission | Signing off, and reopening a signed-off file, need `ACCOUNTANT_SIGNOFF`. Marking a file signed off was previously possible with WRITE alone |
| Reasons | Sending a reviewed or signed-off file back to draft needs a reason. Sending a prepared file back does not |
| Lock | A signed-off file cannot be deleted and a same-named upload cannot supersede it until it is reopened (409 `FILE_LOCKED`) |
| Audit | The log now says what changed (for example `REVIEWED -> SIGNED_OFF`, the reason, uploads as "Version 2"). Migration V1081 adds the nullable `note` column; old rows show no note |
| Not blocked | Files with no recorded preparer (made before this patch) are not blocked, the same carve-out journals use |
| Screen | Workpapers tab asks for the reason in a small dialog (before sending when reopening a reviewed or signed-off file, or when the server asks) and shows the note in the audit log |

Not covered here: review notes and clearance, version comparison, templates and cross-references.

## 2b. Delivered in patch 0348: permission split (V1082)

Approved on 2026-12-03 on the condition that nobody's effective access changes.

| New permission | Covers | Sensitivity |
|---|---|---|
| `ACCOUNTANT_CLIENT_WRITE` | Create, change, archive clients; SARS-agent flag; deadline reminders; document requests | Normal |
| `ACCOUNTANT_PORTAL_MANAGE` | Invite and revoke client portal users | Sensitive |
| `ACCOUNTANT_PRACTICE_MANAGE` | Practice profile | Sensitive |
| `ACCOUNTANT_FICA_WRITE` | Upload and delete FICA documents | Normal |
| `ACCOUNTANT_FICA_APPROVE` | Verify FICA documents; mark a client's FICA complete | Sensitive |
| `ACCOUNTANT_TAX_WRITE` | Generate deadlines (one client or all); record a filing | Normal |
| `ACCOUNTANT_JOURNAL_WRITE` | Create journals, submit for review, client chart of accounts (create, seed) | Financial |
| `ACCOUNTANT_JOURNAL_POST` | Approve and post a journal | Financial |
| `ACCOUNTANT_BILLING_WRITE` | Create and send fee notes; bill a service run | Financial |
| `ACCOUNTANT_PAYMENT_RECORD` | Record a payment against a fee note | Financial |
| `ACCOUNTANT_TIME_WRITE` | Log, change and delete time | Normal |
| `ACCOUNTANT_ENGAGEMENT_WRITE` | Engagement letters; service schedules and runs; prepare, review and send back a financial year | Normal |
| `ACCOUNTANT_WORKPAPER_WRITE` | Workpaper folders and files; mark prepared; delete, restore | Normal |
| `ACCOUNTANT_WORKPAPER_REVIEW` | Mark a workpaper file reviewed (checked in the status endpoint, not in the annotation) | Sensitive |

How it keeps access unchanged:
- V1082 gives every role that holds `ACCOUNTANT_WRITE` all 14 new permissions.
- All 47 endpoints that took `ACCOUNTANT_WRITE` now take the new permission **or** `ACCOUNTANT_WRITE` (`hasAnyAuthority`). A test reads the controllers and the migration and fails if an endpoint, a grant or a metadata row is missing.
- Reads are unchanged: `ACCOUNTANT_READ` still opens every screen. `ACCOUNTANT_SIGNOFF`, `ACCOUNTANT_ASSIGN` and `ACCOUNTANT_ALL_CLIENTS` are unchanged.

How to make a role narrower: take `ACCOUNTANT_WRITE` off the role and leave only what it needs (for example a clerk: `ACCOUNTANT_TIME_WRITE`, `ACCOUNTANT_CLIENT_WRITE`). Until `ACCOUNTANT_WRITE` is removed the role can still do everything, because the old permission is still accepted.

Also in this patch: the workpaper status endpoint now needs `ACCOUNTANT_WORKPAPER_REVIEW` (or the old permission) to mark a file reviewed, and "no one else can review" counts people holding it. The three screens that hide buttons without write access (letters, services, financial year) accept the old permission or `ACCOUNTANT_ENGAGEMENT_WRITE`.

Not done, on purpose: the old-versus-new check on real role data (run `docs/accountant/check-permission-split.sql` after applying, below), the standard role templates, splitting reads, and the IAM manifests (`docs/iam/E6_*`), which need these 14 names added with a decision on whether Administrators hold them.

## 2c. Delivered in patch 0349: postings that cannot happen are no longer silent (no migration)

| Before | Now |
|---|---|
| Missing receivables, revenue or VAT account in the client's chart: a log line, nothing in the ledger, nothing queued | Queued in Accounting's posting-problems queue with a plain reason ("The chart of accounts has no account 1100 (receivables), so fee note FN-0001 was not posted to the ledger") |
| Payment with no bank account, or a bank account not linked to the ledger: a log line | Queued the same way |
| Unexpected error while building the posting: log only | Queued, without replacing a failure the posting had already queued |
| A payment's posting key was a fresh random id | The payment's own id, so a retry from the queue is safe and each payment is one event |
| Portal deadline lookup filtered by client only | Filtered by the grant's tenant and the client |

The posting code moved out of `AccountantService` into `AccountantPostingService` so it can be tested; behaviour for a correct chart is unchanged. Nothing about the fee note itself changes: it is still issued even when the posting is queued, and someone must clear the queue.

## 2d. Delivered in patch 0350: "Needs attention" screen (no migration, read-only)

`GET /api/v1/accountant/attention` (`ACCOUNTANT_READ`) and a new **Needs attention** tab under Work & billing. It reads existing data only and shows, limited to the clients the caller may see (`ClientAccessService`):

| Section | Source | Rule |
|---|---|---|
| Deadlines at risk | `acc_tax_deadlines` PENDING/OVERDUE | Overdue = critical. Due within 14 days = at risk if the client has overdue document requests or FICA not complete, otherwise due soon |
| Clients late with documents | `acc_document_requests` | Open requests past due, or 2+ completed late in 12 months, with the late percentage |
| FICA gaps | `acc_clients`, `acc_fica_documents` | FICA not complete, or an expired document |
| People with too much on | existing workload figures | 3+ overdue deadlines, or 25+ deadlines and service runs in 30 days, or 190+ hours in 30 days |
| Unbilled work over 60 days | existing WIP ageing | 61-90 and over 90 days |
| Billing well below time spent | existing profitability, last 90 days | Billed under 70% of standard value, standard value at least R1 000 |
| Recurring fees to bill | `acc_service_runs` DUE on ACTIVE schedules | Ready now and next 30 days, fee as set on the schedule, **no VAT added** (VAT treatment is still an open decision, see section 5) |

The thresholds are management defaults in `PracticeAttentionRules`, not SARS rules, so they are not part of the practitioner sign-off. Tests: `PracticeAttentionRulesTest` (9 passing in the stub harness). The service SQL and the screen have not been run against a database here.

## 2e. Delivered in patch 0352: "Not posted to ledger" flag on fee notes (no migration)

`GET /api/v1/accountant/clients/{id}/fee-notes/unposted` returns the ids of the client's fee notes whose own ledger posting, or the posting of a payment received against them, is an open row in `acc_posting_failures`. The client fee-note history in Billing shows a "Not posted to ledger" badge on those. The keys come from `PostingStatusRules`, which `AccountantPostingService` now uses too, so the queue key and the lookup cannot drift apart. Tests: `PostingStatusRulesTest` (4 passing in the stub harness). The outstanding list (all clients) does not show the badge yet.

## 2f. Delivered in patch 0353: portal reads are scoped to the grant's tenant (no migration)

The portal home summary, fee note list and fee note PDF no longer look a client, its fee notes, payments or deadline counts up by id alone. They use the tenant on the access grant (`findByTenantAndClient`, `sumOutstandingTotalByTenantAndClient`, `sumPaidAgainstOutstandingByTenantAndClient`, `countUpcomingByTenantAndClient`), and a client that belongs to another tenant is treated as not found. Document requests and FICA documents were already tenant-scoped. Old by-id repository methods are left in place for other callers. Test: `AccountantPortalTenantScopeTest` (Mockito, not run here).

## 2g. Delivered in patch 0354: "Not posted" badge on the outstanding list, and the period-reopen check

The Billing outstanding list now shows the same badge, from `GET /api/v1/accountant/fee-notes/unposted` (unpaid fee notes, limited to clients the caller may see).

**Period reopen, checked.** The shared Accounting engine is well controlled: the lock date moves forward through `ACCOUNTING_ADMIN`, reopening needs the separate `ACCOUNTING_PERIOD_REOPEN` permission (Administrators do not hold it, it is a second-person permission), a reason of at least 10 characters is required, each change is written as an event and logged at WARN, and VAT periods reopen the same way. Fee-note and payment postings from the Accountant module go through that engine, so they respect the lock.

**Finding (not fixed): the Accountant module's own client journals cannot be locked or reopened at all.** `createJournal` refuses a month whose `acc_periods.status` is `LOCKED`, but no code anywhere sets that status or changes it back, so in practice every client month stays open for ever. Closing a client's month (and reopening it with a reason, by a separate permission, with an audit event) is a real build: a migration for the audit table and a permission, two endpoints and a screen. It is listed as gap 9 below.

## 2h. Delivered in patch 0355: read split (V1083) and role templates

`ACCOUNTANT_READ` covered 38 endpoints (earlier text said 35; counted again from the code). V1083 adds five read permissions, granted to every role that holds `ACCOUNTANT_READ`, so nobody's access changes:

| Permission | Endpoints |
|---|---|
| `ACCOUNTANT_CLIENT_READ` (base, 16) | dashboard, clients, client detail, deadlines, time, letters, schedules, runs, document requests, assignments, engagements, portal invites |
| `ACCOUNTANT_FICA_READ` (2) | FICA document list and download |
| `ACCOUNTANT_FINANCE_READ` (9) | journals, trial balance, chart of accounts, fee notes, payments, PDF, debtors, the two "not posted" lists |
| `ACCOUNTANT_PRACTICE_READ` (6) | workload, WIP, profitability, attention, staff time summary, practice profile |
| `ACCOUNTANT_WORKPAPER_READ` (5) | workpaper folders, files, deleted files, download, audit log |

Endpoints accept the new permission or `ACCOUNTANT_READ`, as with the write split. Known limit: the dashboard and the client detail page are base reads and still show a few fee note and journal summary lines. Standard role templates are in `ROLE-TEMPLATES.md`, with `check-role-templates.sql` to see which roles still hold the old permissions. The E6 manifests list the five new names. Tests: `AccountantReadSplitTest` (4 passing in the stub harness).

## 2i. Delivered in patch 0356: service tests for journals and fee notes

`AccountantJournalAndFeeNoteTest` (Mockito, **not run here**: Maven is offline). It pins the current behaviour: an unbalanced journal, a locked month, a signed-off year and a client outside the caller's access are all refused and nothing is saved; a balanced journal is saved as PREPARED; the person who prepared a journal cannot post it but another person can; a journal of another client is not found. For fee notes: a fixed fee with VAT adds the configured rate (15% in the test) and posts revenue with the right subtotal and VAT; without VAT there is none; billed time entries are totalled and marked BILLED; a missing time entry or an inaccessible client stops the fee note before anything is saved or posted. Run `mvn test -Dtest=AccountantJournalAndFeeNoteTest` first; if a mock set-up needs a tweak, it is in the test, not the service.

## 2j. Delivered in patch 0357: closing and reopening a client month (V1084)

Closes gap 9. New permissions `ACCOUNTANT_PERIOD_CLOSE` and `ACCOUNTANT_PERIOD_REOPEN`, given only to roles holding `ACCOUNTANT_SIGNOFF` (nobody could close a month before, so no existing access changes). Endpoints under `/api/v1/accountant/clients/{id}/periods`: `GET ?year=` (twelve months with status and unposted journal count), `POST /{year}/{month}/close`, `POST /{year}/{month}/reopen`. Rules (`PeriodCloseRules`): a month can be closed only after its last day and only when every journal in it is posted or reversed; reopening needs a reason of 10 to 500 characters and is refused while the financial year is signed off. Every close and reopen is written to the new `acc_period_events` table, and reopen is logged at WARN. `createJournal` already refused a LOCKED month, so closing now takes effect with no change to it. A new **Months** view in Journals shows the twelve months with Close and Reopen buttons. Tests: `PeriodCloseRulesTest` (7) and `AccountantPeriodPermissionTest` (2) pass in the stub harness; the SQL and service are not run here. Not done: a closed month does not yet block posting an already-approved journal dated in it (closing needs all journals posted, so this only matters for a journal created after closing, which `createJournal` refuses), and fee note postings go through the shared engine's own lock, not this one.

## 2k. Delivered in patch 0358: finance summaries behind the finance read permission (no migration)

The dashboard and the client detail page are base reads (`ACCOUNTANT_CLIENT_READ`), but they carried finance figures. Now, unless the caller holds `ACCOUNTANT_FINANCE_READ` (or the old `ACCOUNTANT_READ`, which still counts until it is retired), the dashboard shows no unbilled WIP total, no outstanding total and no invoice list, and the client detail leaves out fee notes and journals. Both responses carry `financeHidden: true` so the screens say "Not shown" instead of a misleading R 0.00 or "No fee notes yet". Nothing changes for anyone who holds the old permission. Test: `AccountantFinanceVisibilityTest` (Mockito, not run here). The "known limit" noted in 2h and in the V1083 file comment is closed (the migration comment is left as it was, because editing an applied migration changes its checksum).

## 2l. Delivered in patch 0359: client groups (V1085), first version

A client can be put in one group (a family, a holding structure, a person with their company and trust). V1085 adds `acc_client_groups` and `acc_clients.group_id` (nullable). No new permissions: reads use `ACCOUNTANT_CLIENT_READ`, changes use `ACCOUNTANT_CLIENT_WRITE` (or the old write). Endpoints: `GET/POST /client-groups`, `PUT/DELETE /client-groups/{id}`, `PUT /clients/{id}/group`. Names are unique per practice ignoring case, a group can be deleted only when empty, and members shown are limited to clients the caller may see (assigning needs access to the client). The new **Client groups** screen shows each group's members, how many have FICA incomplete and how many deadlines are overdue. The existing `AccClient` entity is untouched; the group is read and written with SQL, so there is no JPA mapping risk. Tests: `ClientGroupRulesTest` (4) passes in the stub harness; the permission-count tests were updated (51 write and 40 read endpoints). The service SQL is not run here.

Not in this first version, on purpose: group-level billing or one statement for a group, ownership percentages and director links between entities, a group filter on the clients list, and the group on the Needs attention screen. Say which you want next.

## 2m. Delivered in patch 0360: group filter and group labels (frontend only)

The Clients list has a group filter (all groups, one group, or not in a group) and shows each client's group as a badge. The Needs attention screen shows the group name beside each client, so related entities with problems can be seen together. Both use the existing client groups endpoint; no backend or migration change. Checked with the TypeScript compiler only; no component test was added because the sandbox's browser-test setup fails for reasons unrelated to this change.

## 2n. Delivered in patch 0361: suggested client risk rating (no migration)

Until now a client's risk rating (LOW, MEDIUM, HIGH) was typed in by hand. `ClientRiskRules` suggests a rating from data the practice already holds, with the reasons, and `GET /clients/{id}/risk-assessment` and `GET /risk-assessments` return it (client read, limited to clients the caller may see). **It never changes a rating.** The Needs attention screen has a new section listing clients whose suggestion is higher than the rating set, worst first.

Points (management defaults, **for the compliance officer to confirm; this is not a FICA methodology**): FICA not complete 3; no verified documents 2; expired document 2; no verified beneficial ownership document for a company, close corporation, trust, non-profit, partnership or foreign entity 2; trust without a verified deed 1; foreign entity 2; no tax reference 1; no address 1; overdue tax deadlines 1 (or 2 from three). Medium from 3 points, High from 6. The system does not record politically exposed persons, high-risk countries or the nature of the business, so a LOW suggestion is not a clearance, and the screen says so. Tests: `ClientRiskRulesTest` (8) passes in the stub harness; the SQL is not run here.

To make it a real onboarding risk assessment, the practice would need to record those missing facts per client and agree the weights with its compliance officer. That is a question for you, listed with the others.

## 2o. Delivered in patch 0362: one statement for a client group (no migration)

`GET /api/v1/accountant/client-groups/{id}/statement` (finance read) returns every unpaid fee note (sent, partly paid or overdue) of every group member the caller may see, with total, paid, balance and days overdue, subtotals per client, and ageing buckets (current, 1-30, 31-60, 61-90, over 90 days) for the whole group. The Client groups screen has a **Group statement** button with a Print button. If some members are hidden from the caller, the statement says it is not the full balance.

**It is a view, not a new invoice.** Group-level *billing* (one invoice to a paying entity for work done for several members) is deliberately not built: it changes how VAT invoices and ledger postings work and depends on your answer about VAT tax invoices. Each fee note stays with its own client and posts as before. Tests: `GroupStatementRulesTest` (3) passes in the stub harness; the SQL is not run here.

## 2p. Delivered in patch 0363: ownership and director links (V1086)

`acc_client_links` records who holds, directs or benefits from a client: shareholder, director, trustee, beneficiary, member or partner. The holder is another client of the practice or a person who is not a client (**name only; no ID number is stored**, to keep personal information out of this table). No new permissions: reads use `ACCOUNTANT_CLIENT_READ`, changes `ACCOUNTANT_CLIENT_WRITE`. Endpoints: `GET/POST /clients/{id}/links`, `DELETE /client-links/{id}`. Rules (`ClientLinkRules`): shareholders, members and partners need a percentage and the holdings of one kind cannot add up to more than 100%; directors, trustees and beneficiaries carry none; the same link cannot be added twice; a client cannot be linked to itself; clients cannot own each other directly or through other clients. A holder the caller has no access to appears as "A client you do not have access to", not by name. The client workspace has an **Ownership and directors** panel that also shows how much of the shareholding is not accounted for. Tests: `ClientLinkRulesTest` (7) passes in the stub harness; the SQL is not run here.

This records what staff enter. It does not verify ownership against CIPC and does not replace the beneficial ownership document that FICA needs; the risk suggestion still looks for that document.

## 2q. Delivered in patch 0364: trends on the Needs attention screen (V1087)

- **What:** a new table `acc_attention_snapshots` holds one row per practice per day with eight practice-wide counts: overdue deadlines, deadlines in the next 14 days, clients late with documents, clients with a FICA gap, unbilled work, unbilled work over 60 days, overdue debtors, and recurring runs waiting to be billed. The screen shows seven as trends; "deadlines in the next 14 days" is stored for later.
- **How it is captured:** `AttentionSnapshotScheduler` runs daily at 05:55 (Africa/Johannesburg) and calls `AttentionSnapshotService.captureAll`. A failure for one practice is logged and does not stop the others. Capturing twice on one day replaces that day's row.
- **Same definitions as the screen:** the queries use the same rules as `PracticeAttentionService` and `PracticeWorkloadService` (active, non-deleted clients; deadlines PENDING or OVERDUE; unbilled billable time; fee notes SENT, PARTIAL or OVERDUE past their due date).
- **Who sees it:** `GET /api/v1/accountant/attention/trends?days=90` needs `ACCOUNTANT_PRACTICE_READ` (or the legacy read permission) and returns data only to people who see all clients. Everyone else gets `hidden: true` and the screen shows no Trends block. Reason: the snapshots are practice totals, and a user limited to some clients must not be able to work out figures for the rest.
- **Reading the numbers:** every measure is lower-is-better, so a falling line is Improving. The change is the first day shown against the last. A series starting at zero has no percentage. Fewer than two days of history reads as "not enough history yet".
- **No back-fill:** trends begin on the first run after deployment. Past days cannot be rebuilt from today's data without guessing, so none are invented.
- **Limits:** the screen shows a 30 day, 90 day, 6 month or 12 month window. Counts are totals for the whole practice, not per client or per person; a per-person drill-down is still open.
- **Tests:** `AttentionTrendRulesTest` (7), `practiceTrend.logic.test.ts` (5), and `AccountantReadSplitTest` now expects 45 read endpoints.
- **To check after applying:** run the app once and call the scheduler path (or wait for 05:55), then confirm one row per practice in `acc_attention_snapshots`. The SQL is untested here (no database in the sandbox).

## 2r. Delivered in patch 0366: tax rule versioning (V1088)

- **What it is:** versioned rule sets (`acc_tax_rule_sets`) for two kinds of rules, `DEADLINES` and `VAT_INVOICE`, with an event trail (`acc_tax_rule_events`). A set goes DRAFT, SUBMITTED, then APPROVED or REJECTED. An approved set is never edited; a change is a new version with its own effective date, and older approved versions are kept so a past date can still be answered.
- **Approval gate:** approving needs the reviewing practitioner's name, their professional body registration number, the approval date (not in the future), and the SARS or legislative reference, and the approver must be a different person from the proposer. Nothing is approved by default. Until a set is approved and in force the state reads `TAX_RULES_PENDING_APPROVAL`.
- **Permissions:** `ACCOUNTANT_TAX_RULES_MANAGE` (propose, submit) and `ACCOUNTANT_TAX_RULES_APPROVE` (approve, reject). V1088 gives both only to roles that hold `ACCOUNTANT_SIGNOFF`; Administrators do not get them (manifests updated, 418 lines each). Reading the overview uses `ACCOUNTANT_PRACTICE_READ`.
- **What it does not do yet:** the deadline engine still uses its built-in rules. The screen says so. Loading an approved set's content into the engine is deliberately left until a practitioner has confirmed the content, so no unapproved table drives deadlines and no approved-looking label sits on rules nobody checked.
- **Who can use it for gating:** `TaxRuleService.approvedAndInForce(tenant, key, date)`. The tax invoice work (0367) uses it for `VAT_INVOICE`.
- **Screen:** Records > Tax rules.
- **Tests:** `TaxRuleRulesTest` (8), `taxRules.logic.test.ts` (2); `AccountantReadSplitTest` now expects 46 read endpoints.

## 2s. Delivered in patch 0367: tax invoices and credit notes, switched off (V1089)

- **Distinct documents:** a fee note stays a fee note. A tax invoice is a separate document issued *from* a fee note (one per fee note) and copies its lines. A credit note is issued against a tax invoice. Nothing about existing fee note billing changes.
- **Off until confirmed:** issuing needs all four: the practice has confirmed it is VAT registered (and who confirmed it), the practice profile holds a valid VAT number (ten digits, starting with 4), a `VAT_INVOICE` rule set is **approved and in force** (0366), and tax invoices have been switched on. Switching on is refused with the missing items listed. Nobody is assumed to be VAT registered; both flags default to false.
- **Validation before issue:** supplier name, address and VAT number; client name and address (client VAT number only checked when present, because a client need not be registered); date not in the future; description and quantity on every line; lines must add up to the fee note subtotal, VAT worked out from the lines must match the fee note within a cent per line, and subtotal plus VAT must equal the total. The field list is my reading of the VAT Act's tax invoice requirements; **the practitioner who approves the VAT_INVOICE rules must confirm it**. I did not code the R50 and R5,000 thresholds: every invoice is a full invoice.
- **Numbering and immutability:** `TI-000001` and `CN-000001`, sequential per practice and type, not reset each year, taken inside the issuing transaction so a failed issue does not burn a number. A database trigger refuses any update or delete of an issued document or its lines. A mistake is corrected with a credit note.
- **Credit notes:** need a reason, cannot take back more than is left on the invoice (amount and VAT, counting earlier credit notes). **A credit note is recorded and numbered but is not yet posted to the ledger and not taken off the fee note balance** (`ledger_effect = NOT_POSTED`, shown on screen). Posting it needs an accounting decision about the reversal accounts; until then it must be handled in the ledger by a journal.
- **No double posting:** a tax invoice does not post. The fee note already posted revenue and VAT output.
- **Permissions:** `ACCOUNTANT_BILLING_CONFIG` and `ACCOUNTANT_TAX_INVOICE_ISSUE`, partner-only (roles holding `ACCOUNTANT_SIGNOFF`), not Administrators. Reading uses `ACCOUNTANT_FINANCE_READ`. Every issue path checks client access.
- **Screens:** the switch and its missing items on Records > Tax rules; a Tax invoices and credit notes panel in the client workspace, hidden while the gate is closed and the client has no documents.
- **Not built:** a PDF for tax invoices, emailing them, portal access, and a tax invoice for work that has no fee note.
- **Tests:** `TaxInvoiceRulesTest` (12), `AccountantTaxDocumentGuardTest` (4), `taxDocuments.logic.test.ts` (5); `AccountantReadSplitTest` now expects 48 read endpoints.

## 2t. Delivered in patch 0368: retiring the legacy ACCOUNTANT_WRITE and ACCOUNTANT_READ

- **Not a Flyway migration.** Removing access is the one step here that cannot be reasoned about from code alone, because it depends on how each practice's roles are set up. So it is two hand-run scripts in `docs/accountant/`.
- **`check-legacy-readiness.sql` (read only):** lists every role still holding either old permission and how many of the 14 write and 5 read replacements it holds; roles that hold READ without `ACCOUNTANT_ALL_CLIENTS`; and who holds the four sensitive permissions (journal posting, FICA approval, workpaper review, payment recording) so the Administrator decision of 2026-12-03 can be applied on purpose.
- **`retire-legacy-permissions.sql`:** removes `ACCOUNTANT_WRITE` from a role only when the role holds all 14 permissions it was split into, and `ACCOUNTANT_READ` only when it holds all 5 read permissions. Any other role is skipped and listed with how many it is missing, so nobody loses access. It deletes `role_permissions` rows only, never the permission rows, `ACCOUNTANT_ALL_CLIENTS`, `SIGNOFF` or `ASSIGN`. **It is a dry run unless you pass `-v apply=on`**, and it prints the list of what it removed, which is the undo list.
- **Run order:** apply patches, `mvn test`, `check-permission-split.sql`, `check-role-templates.sql`, `check-legacy-readiness.sql`, the script as a dry run, then with `-v apply=on`.
- **Code is ready:** `AccountantLegacyRetirementTest` scans every `@PreAuthorize` in the accountant controllers and fails if any accepts an old permission without a replacement; `legacyPermissionUse.test.ts` does the same for screens. The two places that still name the old permissions in code (`AccWorkpaperController` reviewer check, `AccountantController.canReadFinance`) accept the replacement as well.
- **Tested on a real database here:** V1088 and V1089 applied twice cleanly on PostgreSQL 16 (stub tables for the tables they reference), the immutability trigger refused an update and a delete, and both scripts ran: dry run rolled back, apply committed, a role missing 11 of the 14 write permissions and a role missing 3 of the 5 read permissions were skipped. It was not run against your real data or the full Flyway chain.
- **After it is applied:** the old permission rows stay in the catalogue. Dropping them and removing the names from the code is a later clean-up once no role has held them for a release.

## 2u. Delivered in patch 0369: client engagement lifecycle (V1090)

- **Stages:** ONBOARDING, ACTIVE, PAUSED, OFFBOARDING, CLOSED, with the history of every move (`acc_client_lifecycle`, `acc_client_lifecycle_events`). A client with no recorded stage is ACTIVE (or CLOSED if it was already deactivated), so no existing client changes. An untracked active client can be put into onboarding.
- **Allowed moves:** onboarding to active or closed; active to paused or offboarding; paused to active or offboarding; offboarding to closed or back to active; closed to active.
- **Readiness checks:** going live from onboarding needs FICA complete and an accepted engagement letter. Closing (other than abandoning an onboarding) needs no unbilled time, no unpaid fee notes, no open tax deadlines and no open document requests. The screen shows what is missing before anyone tries.
- **Override:** a client that is not ready can be moved anyway only by someone holding `ACCOUNTANT_SIGNOFF`, with a reason of at least 10 characters. The event records that it was overridden and what was outstanding.
- **Reasons:** every move needs a reason of at least 10 characters except starting onboarding and finishing a clean onboarding.
- **Side effect to know about:** moving to CLOSED sets the client inactive (`acc_clients.active = false`), which hides it from the active lists, deadlines, attention and billing runs that already skip inactive clients. Moving back to ACTIVE reactivates it. Paused clients stay active; pausing does not stop deadline reminders or recurring runs yet.
- **Permissions:** no new permission. Reading uses `ACCOUNTANT_CLIENT_READ`; moving uses `ACCOUNTANT_CLIENT_WRITE`. Client access is checked on every call.
- **Not built:** automatic stage changes, a pipeline of prospects before a client record exists, stopping recurring runs when a client is paused, and a lifecycle column or filter on the client list.
- **Tests:** `ClientLifecycleRulesTest` (12), `lifecycle.logic.test.ts` (4); write endpoints now 54 and read endpoints 50 in the two source scans.
- **Not run here:** the readiness queries and V1090 against a real database (the table and column names were copied from existing services and migrations).

## 2v. Delivered in patch 0370: document checklist and suggestions (no migration)

- **What it is:** for a client and financial year, a starting list of the documents a practice usually needs (bank statements, invoices, payroll, loans, assets, last year's statements for businesses; IRP5, medical aid, retirement, investment certificates, rental, logbook, donations for people; trust deed, resolutions, distributions for trusts; constitution and donation records for NPOs; VAT returns when the client has a VAT number). Each line shows RECEIVED, REQUESTED or MISSING.
- **How it decides:** a line is RECEIVED when a file in that year's workpaper folders has a matching name, or a request that named it was completed. It is REQUESTED when an open request names it. Otherwise MISSING. Matching uses keywords in file names and request wording only (the longest keyword wins). **Nothing reads inside a document.** This is the rules-based part of document intelligence; reading contents (OCR or an AI model) would send client documents to a provider and needs a provider, privacy and cost decision first.
- **Asking for what is missing:** one button creates a normal document request listing the missing lines, with an optional due date (not in the past). It goes through the existing request service, so the client is emailed exactly as for any other request, and the lines are recognised as REQUESTED afterwards.
- **A starting point, not advice:** which documents a client really needs depends on their circumstances. The lists are built into the code, not editable per practice yet, and should be reviewed by the practice. Practice-editable checklists are the obvious next step.
- **Default year:** the latest financial year that has ended for that client's year end; the screen lets you change it.
- **Permissions:** reading uses `ACCOUNTANT_CLIENT_READ`, requesting uses `ACCOUNTANT_CLIENT_WRITE`; client access is checked. No new permission and no migration.
- **Tests:** `DocumentChecklistRulesTest` (9, including that every label is recognised as its own item so a request the system makes is matched later), `documentChecklist.logic.test.ts` (3); write endpoints now 55 and read endpoints 51 in the source scans.
- **Not run here:** the queries against a real database, and the request email.

## 2w. Delivered in patch 0371: multi-branch support (V1091)

- **What a branch is:** an office of the practice. `acc_branches` holds name, optional short code (JHB), city and an on/off switch. A client is in at most one branch (`acc_clients.branch_id`, the same shape as client groups). A client with no branch is just "no branch", so a single-office practice sees nothing new except an empty Branches screen.
- **What it does:** organises clients by office, shows per branch the number of clients, how many have FICA incomplete and how many overdue deadlines, adds a branch filter to the client list, and lets a client be moved between branches.
- **What it deliberately does not do:** **a branch does not limit who can see a client.** Visibility still follows client assignment and `ACCOUNTANT_ALL_CLIENTS`. Counts and member lists only include clients the caller can see, so a branch total can differ between two users. Restricting staff to their own branch, branch-level billing and branch-specific fee schedules, numbering or letterheads are not built. Each is a real change to access or billing and needs a decision first (does a branch manager see only their office? does each branch invoice under its own details?).
- **Rules:** unique name and unique short code per practice (case-insensitive); a branch can be deleted only when no client is in it (counted including clients the caller cannot see); a switched-off branch takes no new clients but keeps the ones it has.
- **Permissions:** no new permission. Creating, renaming, switching and deleting branches use `ACCOUNTANT_PRACTICE_MANAGE` (a practice-structure change); assigning a client uses `ACCOUNTANT_CLIENT_WRITE` and checks client access; listing uses `ACCOUNTANT_CLIENT_READ`.
- **Screens:** Clients > Branches, and a branch filter on the client list (shown once a branch exists).
- **Tests:** `BranchRulesTest` (5), `branches.logic.test.ts` (2); write endpoints now 59 and read endpoints 52 in the source scans. V1090 and V1091 applied twice on PostgreSQL 16 (stub client table without `tenant_id`, so the client index line could not be checked there) and the unique branch code was enforced.
- **Not run here:** the overview queries against a real database.

### 2x. Usage metering (patch 0372)

Counts how much of the Accountant module each practice uses, so usage can be reported now and priced later. It measures only. Nothing is limited or blocked, because the module pricing tiers are not final. The platform's own seat limit on the plan is unchanged.

- **Table** `acc_usage_snapshots` (V1092): one row per practice per day. Active clients, staff using the module (active users holding any `ACCOUNTANT_` permission), client portal users, branches, fee notes, tax documents and document requests this month, documents stored and storage in bytes.
- **Daily job** at 05:58 Africa/Johannesburg records every practice that has Accountant data. One practice failing is logged and does not stop the others. Running it twice in a day replaces that day's row.
- **Monthly view**: things that exist at a point in time (clients, staff, portal users, documents, storage) are shown at their highest in the month, since that is what a seat or tier would have had to cover. Things done in the month (fee notes, tax documents, requests) are the month's last figure.
- **Screen**: Accountant > Records > Usage. Today's counts and the last 12 months. Needs `ACCOUNTANT_PRACTICE_MANAGE`. Counts only, no client details.
- **Not done**: no limits, no warnings, no invoicing from usage. Those wait for final pricing tiers.
- **Checks**: rules test (5), screen helper test (3), syntax check, type check. Migration V1092 was later run twice on PostgreSQL 16 (re-runnable); the daily upsert replaces the same day's row. The measuring queries themselves were not run.

### 2y. FICA risk profile with PEP per linked person (patch 0373)

A structured profile per client, recorded as facts. It does not change the client's risk rating, block anything, or decide who is high risk. The rating weights are still the fixed management defaults in `ClientRiskRules`; versioned, approved rules are the next phase.

- **Profile** (`acc_fica_profiles`, V1093): business type, country (two-letter code), purpose of the relationship, source of funds, whether beneficial owners are confirmed, a screening note, last reviewed, next review due (default 12 months, a management default for the compliance officer to confirm).
- **PEP per linked person** (`acc_fica_person_checks`): one check for each owner, director, trustee or partner linked in 0363. Status: not a PEP, domestic PEP, foreign PEP, family member or close associate, or not checked yet. A completed check needs how it was checked (client declaration, public sources, screening service, other) and the date; a PEP or associate also needs a note on the position or relationship.
- **Flags**: a foreign PEP is flagged high (senior approval and a source-of-funds check needed). A domestic PEP or an associate is flagged for an individual assessment. An unchecked person, missing facts, unconfirmed owners for an entity that has them, and an overdue review are flagged as incomplete or for review. The overall line is a suggestion for a person, never a rating.
- **No country list**: the system keeps no list of high-risk countries. That list belongs to the compliance officer and comes with the versioned rules.
- **History** (`acc_fica_profile_events`): every save, check and review is logged with who and when. Nothing in it is edited by the application.
- **Access**: new permissions `ACCOUNTANT_FICA_PROFILE_READ` and `_WRITE`, given only to roles that already hold `ACCOUNTANT_FICA_APPROVE`. Administrators do not get them. Client visibility rules still apply. The panel appears in the client workspace only for people holding the read permission, and nothing here is shown on the client portal.
- **Accountable institution**: `GET/PUT /api/v1/accountant/fica-settings` records whether the practice has confirmed it is an accountable institution under the FIC Act. It starts as not confirmed, the profile screen says so, and nothing is switched on or off by it. Setting it needs `ACCOUNTANT_PRACTICE_MANAGE`.
- **Checks**: `FicaProfileRulesTest` (11) and `ficaProfile.logic.test.ts` (7) pass, with syntax and type checks. V1093 was later run twice on PostgreSQL 16, with the profile and PEP upserts, the people query, the allowed-value checks, and the cascade from a deleted link to its PEP check exercised on real rows. Retention rules for this data are still to be set by the practice.

### 2z. Versioned client-risk rules with approval history (patch 0374)

The fixed weights in `ClientRiskRules` are now a parameter. With no approved rule set the suggestions use the same built-in weights as before and the screens say they are not approved. Nothing about existing behaviour changes until the practice approves a set.

- **Rule sets** (V1094: `acc_risk_rule_sets`, `acc_risk_rule_weights`, `acc_risk_rule_events`): numbered versions with an effective date and a summary of what changed. Each holds points (0 to 10) for every factor, where Medium and High start, and the practice's high-risk country list. The factors are the ten existing ones plus three new ones: a foreign PEP, a domestic PEP or associate, and a high-risk country. The new three are 0 in the built-in defaults, so the old scores do not move.
- **Life cycle**: draft, submitted, approved or rejected. The approved set in force on a date is the latest effective date on or before it. A person who proposes a set cannot approve it. Every step is logged with who and when.
- **Compliance officer**: `acc_risk_settings`. **A rule set cannot be approved until a compliance officer is named.** If the officer is linked to a user, only that user can approve. The officer's name is stamped on each approval. The practice has not named one yet, so approval stays blocked until it does.
- **No country list is supplied**: the list starts empty. The officer decides it, and it is part of the approved version.
- **Recorded assessments** (`acc_risk_assessments`): someone with the FICA profile write permission can record today's suggestion for a client. It keeps the score, the factors, the client's rating at the time and the rule version used. A database trigger refuses any edit or delete. When the rules change, old records are not touched; the client panel marks them "the rules have changed since" so a new one can be recorded. The client's own rating is still only changed by staff.
- **PEP and country in the suggestion**: counted only for people who hold `ACCOUNTANT_FICA_PROFILE_READ`. Everyone else, and the practice attention list, get the suggestion without them, so PEP data does not leak through the factor text.
- **Screen**: Accountant > Records > Risk rules (versions, differences from the version before, officer, propose, submit, approve, reject). Needs `ACCOUNTANT_FICA_PROFILE_READ` to open. New permissions `ACCOUNTANT_RISK_RULES_MANAGE` and `_APPROVE`, given to roles holding `ACCOUNTANT_SIGNOFF`.
- **Checks**: `RiskRuleRulesTest` (9), `ClientRiskRulesTest` (13, including the unchanged-defaults check), `riskRules.logic.test.ts` (7), syntax and type checks. V1094 was later run twice on PostgreSQL 16: the permission rows and metadata, the threshold and points checks, and the trigger that refuses any edit or delete of a recorded assessment were exercised. One consequence: a recorded assessment cannot be removed even by deleting its client, so clients are closed or soft-deleted, never hard-deleted. The service SQL was not run.
- **Still open**: who the compliance officer is, the approved weights and country list, and whether the practice is an accountable institution.

### 2aa. Screen polish (patch 0376)

A visual and accessibility pass over the Accountant screens added in this upgrade. No behaviour, permission or data change.

- **One shared look**: `pages/accountant/ui.tsx` holds the card, field, button (quiet, primary, destructive), table and notice styles, and a labelled `Field`. The screens below stopped carrying their own copies. The section had about eight input styles and six button styles before this.
- **Scoped stylesheet**: `styles/accountant.css` (class `hf-acc`, applied to the Accountant section panel, the same way fuel does it) adds keyboard focus rings, disabled states, table header and row hover, an even gap between buttons, responsive form grids and reduced-motion handling. It reads theme tokens, so dark mode follows. Other modules are unaffected.
- **Screens moved onto it**: Usage, Risk rules, FICA risk profile, Tax rules, Branches, Groups, client lifecycle, document checklist, client links, tax documents, and the attention trends tables. Each now has one clear primary action, Reject and Delete in a destructive style, and errors in the shared notice (they used a fixed red that ignored dark mode).
- **Accessibility**: every field is inside its label, so it is announced and clickable; weight inputs have names; tables have header scopes and a caption where a reader needs the rule; errors are announced; status is a chip with words (and an icon for the FICA overall line), never colour alone; headings keep their weight and lists their bullets.
- **Checked by rendering**: the Usage, Risk rules and FICA profile screens were rendered in a real browser at desktop and phone width and in light and dark, with sample data. That caught two things the type check and unit tests did not: a type imported as a value in `UsageTab` that would have stopped the Usage screen loading in the app (fixed, along with the same slip in three other files), and headings and bullets lost to the global reset (fixed).
- **Not changed**: the older Clients, Deadlines, Time, Billing, Journals and Workpapers screens and the practice settings dialog keep their larger form style. They are original screens with a different density; moving them is a separate, riskier change.
- **Not checked**: the other polished screens were not rendered, only type-checked; look at them in the app.

### 2ab. Startup fix: bean names (patch 0379)

The app compiled but would not start: the accountant `BranchService` and `UsageService` had the same Spring bean name as services of the same name in the `security` and `usage` modules. Both now carry an explicit name (`accountantBranchService`, `accountantUsageService`), the way `invoicingBranchService` already does. `BeanNameClashTest` reads the source and fails if any two beans share a name, so this shows up in `mvn test` rather than at startup.

### 2ac. Documentation suite (patch 0380)

A full documentation set now lives in this folder; start at [README.md](README.md). It has fifteen numbered documents (overview, architecture, data model, API reference, permissions, business rules, user guide, operations runbook, compliance and data protection, testing, developer guide, decisions and open items, changelog, glossary, client portal guide) and an addendum to [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md) for the eight permissions added after it was written.

- The API reference, table dictionary, permission catalogue and test inventory are **generated** by `tools/generate-reference.py` from the controllers, migrations and tests. `--check` reports whether they are current.
- Statements in the documents were checked against the code. Several wrong first drafts were corrected (for example, access refusals are 403 `CLIENT_NOT_ASSIGNED`, not 404).
- Not verified: anything that needs a running application or database beyond what is listed under "what has been run" in [10-TESTING.md](10-TESTING.md).
- Statutory retention periods in 09 were checked against public sources; have the practice's compliance adviser confirm them before relying on them.

## 3. Gaps found, in the order to close them

| # | Gap | Why it matters | Size |
|---|---|---|---|
| 1 | One coarse `ACCOUNTANT_WRITE` covers 47 endpoints | A junior can do anything a manager can | **Split delivered in patch 0348 (section 2b).** Reads split and templates written in patch 0355 (section 2h). Still to do: take `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ` off roles one by one, then retire both old permissions |
| 2 | Fee-note and payment postings were skipped, not queued, when accounts were missing in the chart | The fee note looked complete but had no ledger entry and no one was told | **Done in patch 0349 (section 2c).** Still open: a "not posted" flag on the fee note list |
| 3 | **Document type, validation, numbering and switch done in 0367, off by default; PDF, email and credit note posting still open.** No tax-invoice document type; fee note is the only document | A VAT-registered practice cannot issue a compliant invoice | Medium: validation rules (supplier, VAT number, serial number, date, description, values), immutable numbering, credit notes |
| 4 | Portal deadline repository query was not tenant-scoped on its own | Defence in depth against a later refactor | **Done in patch 0349.** Still open: the portal's other client-only lookups (fee notes, upcoming-deadline count, requests) |
| 5 | Journal and fee-note services have no service-level tests | Money paths without tests | **Fee-note and payment posting now covered (0349).** Still open: journal create/approve/post, fee-note generation and the PDF |
| 6 | Tax deadline rules not checked against current SARS rules and tax years. **Versioning and approval gate done in 0366**; the built-in rules are still unapproved and still drive deadlines | Wrong dates or periods | Needs a named tax practitioner to approve content |
| 7 | Period reopen controls and reasons for ledger periods | Not checked: the shared Accounting engine owns periods | Check first |
| 8 | Engagement lifecycle, client groups and entities (first version in 0359), onboarding risk scoring (suggestion only, 0361), document intelligence, practice intelligence, multi-branch, usage metering | The commercial plan | Large: each its own phase |
| 9 | **Done in 0357.** Client months could not be closed or reopened: `acc_periods.status` is read but never written | `AccountantService.createJournal` | Medium: new permission, audit table, two endpoints, screen |

## 4. Recommended order

1. **Done: workpaper review controls (0347).**
2. Small hardening patch: items 2, 4 and 5 (queue skipped postings, tenant-scope the portal query, tests for fee note and payment posting).
3. Permission split (item 1), with the default role templates from the plan, shipped so existing roles keep working.
4. Tax invoice document and validation (item 3), after a tax practitioner confirms the field list.
5. ~~Practice intelligence screens~~ done in 0350 (first version). Trends over time done in 0364. Still to add: per-person drill-down.
6. Engagement lifecycle and client groups, then document intelligence, then enterprise features.

## 5. Decisions (recorded 2026-12-03)

| Question | Answer | Effect on the build |
|---|---|---|
| Split `ACCOUNTANT_WRITE` into domain permissions | Approved; existing access kept during migration | Done (V1082, V1083) |
| VAT tax invoices or fee notes | **Not confirmed.** Do not assume the practice is VAT-registered | Keep fee notes, tax invoices and credit notes as separate document types. Design so tax invoices can be switched on later, but production issuance is gated on confirmation. Group billing only once legal entity, supplier, recipient and VAT treatment are established. Group statement view stays |
| Named tax practitioner | **Not yet named** | Versioned deadline and VAT rule tables may be built, but rules stay in `TAX_RULES_PENDING_APPROVAL`. Marking rules approved needs a named reviewer, approval date and a SARS or legislative reference |
| Administrator and the four sensitive permissions | **Not by default.** Journal posting: no. FICA approval: no. Workpaper review: no. Payment recording: yes only if operationally needed, and kept separate from payment approval | Applies to **new and future role templates**. Existing holders keep access during migration. Sensitive permissions are granted separately, maker-checker on material actions, and every approval records user, time, reason and evidence |
| PEP, country and business type | **Yes**, as a structured FICA risk profile | PEP status belongs to the **people linked to a client** (the links added in 0363), not one yes/no on a company. Foreign PEP is high risk; domestic PEP needs an individual assessment. Sensitive data: restricted access, source, history, retention. First confirm whether the practice is an accountable institution under the FIC Act |
| Who signs off risk weights | **Compliance officer not yet named** | Compliance officer proposes; senior management approves; the system administrator configures without approval authority. Risk rules must be versioned with effective dates, approval history, reason for change and recalculation history. Old assessments are never silently overwritten |
| Pricing tiers final | Still open | Gates usage limits |

**Gated until the practice signs off:** tax invoice issuance, certified deadline rules, approved risk-weight calculations. The current risk suggestion (0361) stays a suggestion that changes nothing.

**Still needed from the practice:** its current billing document type, the tax practitioner's name, the compliance officer's name, and whether it is an accountable institution.

**Build order now:** engagement lifecycle, document checklist, branches and usage metering as planned, plus two new phases: (a) the structured FICA risk profile with PEP per linked person, and (b) versioned risk rules with approval history, replacing the fixed weights in `ClientRiskRules`. Phase (b) must not mark any rule set approved until a compliance officer is named.
