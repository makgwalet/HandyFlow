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

## 3. Gaps found, in the order to close them

| # | Gap | Why it matters | Size |
|---|---|---|---|
| 1 | One coarse `ACCOUNTANT_WRITE` covers 47 endpoints (client edits, journals, fee notes, payments, FICA, time) | A junior can do anything a manager can. Split into domain permissions (client, FICA, journal, billing, workpaper, tax) with a migration that grants each new permission to every role holding WRITE today, so no one loses access, then removing it role by role | Large: touches every controller and the role screens |
| 2 | Fee-note and payment postings are skipped, not queued, when accounts are missing in the chart | The fee note looks complete but has no ledger entry and no one is told | Small: call `recordPostingFailure` instead of returning, add a "not posted" flag on the fee note list |
| 3 | No tax-invoice document type; fee note is the only document | A VAT-registered practice cannot issue a compliant invoice | Medium: validation rules (supplier, VAT number, serial number, date, description, values), immutable numbering, credit notes |
| 4 | Portal deadline repository query is not tenant-scoped on its own | Defence in depth against a later refactor | Small: add tenant to the query and a test |
| 5 | Journal and fee-note services have no service-level tests | Money paths without tests | Medium |
| 6 | Tax deadline rules not checked against current SARS rules and tax years; no rule versions | Wrong dates or periods | Medium: needs a tax practitioner's review |
| 7 | Period reopen controls and reasons for ledger periods | Not checked: the shared Accounting engine owns periods | Check first |
| 8 | Engagement lifecycle, client groups and entities, onboarding risk scoring, document intelligence, practice intelligence, multi-branch, usage metering | The commercial plan | Large: each its own phase |

## 4. Recommended order

1. **Done: workpaper review controls (0347).**
2. Small hardening patch: items 2, 4 and 5 (queue skipped postings, tenant-scope the portal query, tests for fee note and payment posting).
3. Permission split (item 1), with the default role templates from the plan, shipped so existing roles keep working.
4. Tax invoice document and validation (item 3), after a tax practitioner confirms the field list.
5. Practice intelligence screens (unbilled WIP, late-document clients, overload) using the data that already exists, before any new data collection.
6. Engagement lifecycle and client groups, then document intelligence, then enterprise features.

## 5. Decisions needed from you

| Question | Why |
|---|---|
| May I split `ACCOUNTANT_WRITE` into domain permissions, keeping every current WRITE holder on all of them at first? | It is the largest change and affects the role screens |
| Does the practice issue VAT tax invoices today, or only fee notes? | Decides whether item 3 comes before item 1 |
| Who will confirm the SARS deadline and VAT invoice rules? | I can build the rule tables but not certify them |
| Are the pricing tiers in the product plan final? | Usage limits (active clients, users) need entitlement checks |
