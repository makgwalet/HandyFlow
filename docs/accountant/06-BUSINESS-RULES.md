# Accountant: business rules

Every rule the module enforces, with the numbers. Rules are kept in pure classes named `*Rules` (no database, no Spring) so each one has a fast test. The class that holds each rule is named in its section.

Conventions used below: "refused" means the server returns an error and saves nothing; "recorded" means an event row is written with who, when and why; a **reason** is free text with the stated length limits.

Contents: [1 Clients](#1-clients) · [2 Financial years](#2-financial-years-engagements) · [3 Time, fee notes, payments](#3-time-fee-notes-and-payments) · [4 Posting to the ledger](#4-posting-to-the-ledger) · [5 Client journals and months](#5-client-journals-and-months) · [6 Tax deadlines](#6-tax-deadlines) · [7 Tax rule versions](#7-tax-rule-versions) · [8 Tax invoices and credit notes](#8-tax-invoices-and-credit-notes) · [9 FICA](#9-fica) · [10 Risk suggestion and risk rules](#10-risk-suggestion-and-versioned-risk-rules) · [11 Workpapers](#11-workpapers) · [12 Document requests and checklist](#12-document-requests-and-checklist) · [13 Recurring services](#13-recurring-services) · [14 Practice intelligence](#14-practice-intelligence) · [15 Usage metering](#15-usage-metering) · [16 Client portal](#16-client-portal) · [17 Scheduled jobs](#17-scheduled-jobs)

---

## 1. Clients

### 1.1 Client record

A client has an entity type (`INDIVIDUAL`, `ARTIST`, `SOLE_PROP`, `PTY_LTD`, `CC`, `TRUST`, `NPO`, `PARTNERSHIP`, `TRADER`, `FOREIGN`, `OTHER`), a trading name, tax and VAT references, a financial year-end month, a VAT category, an active flag, and optional group and branch. A client may carry a TCS PIN expiry that the scheduler watches (section 17).

**Archiving** a client is refused while fee notes are outstanding (409 `CLIENT_HAS_OUTSTANDING_INVOICES`).

### 1.2 Groups (`ClientGroupRules`, `GroupStatementRules`)

- A client is in at most one group. Names are unique per practice, ignoring case.
- A group can be deleted only when it is empty.
- Members shown are limited to clients the caller may see; assigning a client to a group needs access to that client.
- **Group statement**: every unpaid fee note (SENT, PARTIAL or OVERDUE) of every visible member, with total, paid, balance and days overdue, subtotals per client, and ageing buckets (current, 1-30, 31-60, 61-90, over 90 days). If some members are hidden from the caller, the statement says it is not the full balance. **It is a view, not an invoice**: group-level billing is deliberately not built.

### 1.3 Ownership and director links (`ClientLinkRules`)

- Kinds: shareholder, director, trustee, beneficiary, member, partner. The holder is another client or a person who is not a client (**name only, no ID number**).
- Shareholders, members and partners need a percentage; holdings of one kind cannot add up to more than 100%. Directors, trustees and beneficiaries carry no percentage.
- The same link cannot be added twice; a client cannot be linked to itself; clients cannot own each other, directly or through other clients (cycle check).
- A holder the caller cannot see appears as "A client you do not have access to".
- This records what staff enter. It does not verify ownership against CIPC and does not replace the beneficial-ownership document FICA needs.

### 1.4 Branches (`BranchRules`)

- A branch is an office: name, optional short code, city, on or off. A client is in at most one branch.
- Name and short code are unique per practice, ignoring case. A branch can be deleted only when no client is in it, **counting clients the caller cannot see**. A switched-off branch takes no new clients but keeps the ones it has.
- **A branch does not limit who can see a client.** Visibility still follows assignment and `ACCOUNTANT_ALL_CLIENTS`.
- Admin (create, rename, switch, delete) needs `ACCOUNTANT_PRACTICE_MANAGE`; assigning a client needs `ACCOUNTANT_CLIENT_WRITE`.

### 1.5 Lifecycle (`ClientLifecycleRules`, `ClientLifecycleService`)

Stages: `ONBOARDING`, `ACTIVE`, `PAUSED`, `OFFBOARDING`, `CLOSED`. A client with no recorded stage is `ACTIVE` (or `CLOSED` if already deactivated), so nothing changed for existing clients.

| From | May move to |
|---|---|
| ONBOARDING | ACTIVE, CLOSED |
| ACTIVE | PAUSED, OFFBOARDING |
| PAUSED | ACTIVE, OFFBOARDING |
| OFFBOARDING | CLOSED, ACTIVE |
| CLOSED | ACTIVE |

- **Readiness**: going live from onboarding needs FICA complete and an accepted engagement letter. Closing (other than abandoning an onboarding) needs no unbilled time, no unpaid fee notes, no open tax deadlines and no open document requests. The screen shows what is missing before anyone tries.
- **Override**: a client that is not ready can be moved anyway only by someone holding `ACCOUNTANT_SIGNOFF`, with a reason of at least 10 characters. The event records the override and what was outstanding.
- **Reasons**: every move needs a reason of at least 10 characters, except starting onboarding and finishing a clean onboarding.
- **Side effect**: moving to `CLOSED` sets the client inactive, which hides it from active lists, deadlines, attention and billing runs. Moving back to `ACTIVE` reactivates it. Paused clients stay active; **pausing does not yet stop deadline reminders or recurring runs**.
- Refusals are 400 `LIFECYCLE_MOVE`.

---

## 2. Financial years (engagements)

`EngagementRules`, `EngagementService`. One engagement per client per financial year. A financial year is named by the year it **ends**: with a 28 February year end, 1 March 2025 to 28 February 2026 is year 2026; a December year end is the calendar year.

```
OPEN --prepare--> PREPARED --review--> REVIEWED --sign off--> SIGNED_OFF
  ^                   |                    |                      |
  +------- send back (reason) -------------+     reopen (partner, reason 10-500) 
```

| Step | Who | Rule |
|---|---|---|
| Prepare | `ACCOUNTANT_ENGAGEMENT_WRITE` | Only an open year |
| Review | `ACCOUNTANT_ENGAGEMENT_WRITE` | Only a prepared year; the reviewer cannot be the preparer |
| Sign off | `ACCOUNTANT_SIGNOFF` | Only a reviewed year; not by the preparer, unless nobody else holds the permission, in which case it is allowed and **logged**. Unposted journals in the year block it ("N journal(s) in this year are not posted. Post or reverse them first") |
| Reopen a signed-off year | partner | Reason of 10 to 500 characters; 403 for a non-partner |
| Journals | | A signed-off year takes no more journals (400 `ENGAGEMENT_SIGNED_OFF`) |

Refusals are 400 `ENGAGEMENT_REFUSED`. Every transition is written to `acc_engagement_events`.

---

## 3. Time, fee notes and payments

### 3.1 Time

Time entries are per client and staff member, billable or not, with a rate. Billing a time entry marks it `BILLED`. Billing only unbilled billable time prevents double billing. A missing time entry or an inaccessible client stops a fee note before anything is saved or posted.

### 3.2 Fee notes (`AccountantService`, `FeeNoteNumberGenerator`)

- A **fee note is the practice's billing document**. It is labelled FEE NOTE and is **not** relabelled as a tax invoice.
- Number format `FN-YYYY-NNNNN`, allocated from `acc_fee_note_sequences` with an atomic update, so concurrent requests cannot produce the same number.
- Statuses: `DRAFT`, `SENT`, `PARTIAL`, `PAID`, `OVERDUE`, `WRITTEN_OFF`.
- A fixed fee or billed time is totalled; when VAT applies, VAT is the subtotal times the configured rate (`VatRateProvider`), rounded half-up to the cent.
- Creating a fee note needs `ACCOUNTANT_BILLING_WRITE`. A fee note is still issued even when its ledger posting is queued (section 4); someone must clear the queue.
- A daily job marks sent fee notes past their due date `OVERDUE`.

### 3.3 Payments

- Recording a payment needs `ACCOUNTANT_PAYMENT_RECORD`, separate from raising the fee note.
- A payment sets the fee note `PARTIAL` or `PAID`.
- The payment's own id is its posting key, so a retry from the queue is safe and each payment is exactly one ledger event.

---

## 4. Posting to the ledger

`AccountantPostingService`, `PostingStatusRules`. Fee notes and payments are posted to the practice's own ledger through the shared Accounting engine, so they respect its lock date.

| Situation | What happens |
|---|---|
| Normal | One posting per event, with an idempotency key (`postOnceOrRecord`) |
| The client's chart lacks the receivables, revenue or VAT account | Not posted; **queued** in the Accounting posting-problems queue with a plain reason ("The chart of accounts has no account 1100 (receivables), so fee note FN-0001 was not posted to the ledger") |
| Payment with no bank account, or a bank account not linked to the ledger | Queued the same way |
| Unexpected error building the posting | Queued, without replacing a failure the posting had already queued |
| A tax invoice | **Does not post.** The fee note already posted revenue and VAT output |
| A credit note | **Not posted yet** and not taken off the fee note balance (`ledger_effect = NOT_POSTED`, shown on screen). It needs an accounting decision about the reversal accounts; until then handle it in the ledger by journal |

The fee note history and the outstanding list show a **Not posted to ledger** badge on fee notes whose own posting, or a payment's posting, is an open row in `acc_posting_failures`.

---

## 5. Client journals and months

### 5.1 Journals (`AccountantService`)

- Debits must equal credits (400 `JOURNAL_UNBALANCED`).
- Status flow `PREPARED` to `REVIEWED` (submit for review) to `APPROVED` to `POSTED`; a posted journal can be `REVERSED`. Each step refuses a journal in the wrong state.
- The person who prepared a journal cannot approve and post it (400 `SAME_PERSON`); someone else holding `ACCOUNTANT_JOURNAL_POST` can.
- A journal dated in a locked month is refused (400 `PERIOD_LOCKED`), as is one in a signed-off year (400 `ENGAGEMENT_SIGNED_OFF`).
- A journal of another client is not found.

### 5.2 Closing and reopening a client month (`PeriodCloseRules`)

| Rule | Detail |
|---|---|
| Close | Only after the month's last day, and only when every journal in the month is posted or reversed. Needs `ACCOUNTANT_PERIOD_CLOSE` |
| Reopen | Needs `ACCOUNTANT_PERIOD_REOPEN`, a reason of 10 to 500 characters, and is refused while the financial year is signed off |
| Effect | `acc_periods.status = LOCKED`; `createJournal` already refuses a locked month |
| Audit | Every close and reopen is written to `acc_period_events`; reopen is logged at WARN |

Refusals are 400 `CLOSE_REFUSED` and `REOPEN_REFUSED`.

This is the Accountant module's **own** month control for client books. The practice's own ledger is controlled by the shared Accounting engine: its lock date moves forward through `ACCOUNTING_ADMIN`, reopening needs `ACCOUNTING_PERIOD_REOPEN` (a second-person permission Administrators do not hold) with a reason of at least 10 characters, and each change is an event.

---

## 6. Tax deadlines

`DeadlineEngine`. Generated per client for a year, one client or all clients (`ACCOUNTANT_TAX_WRITE`).

| Type | Rule built in |
|---|---|
| `EMP201` | 7th of each month; if a weekend or public holiday, the last business day before |
| `VAT201` | 25th of the month after period end; bi-monthly for category A (Feb, Apr, Jun, Aug, Oct, Dec) and B (Jan, Mar, May, Jul, Sep, Nov), monthly for C, annual for E (month after year end); same weekend rule |
| `ITR14` | 12 months after the financial year end |
| `ITR12` | 23 January following the tax year (eFiling window October to January) |
| `IRP6` | P1: 6 months after year end; P2: at year end; P3: 6 months after year end |
| `EMP501` | 31 May (reconciliation year ends 28 February) |
| `CIPC_RETURN` | Anniversary of registration |

**These rules are built into the code and are not approved.** The versioning and approval gate (section 7) exists, but the engine does not read an approved set yet, on purpose, so that no unchecked table drives deadlines and nothing labelled "approved" sits on rules nobody checked. Their correctness against current SARS rules has not been reviewed by a tax practitioner. The system **records and reminds; it submits nothing to SARS.**

Statuses: `PENDING`, `OVERDUE`, `FILED`. A daily job flips overdue deadlines and sends reminders at 30, 7 and 1 days.

---

## 7. Tax rule versions

`TaxRuleRules`, `TaxRuleService`. Two kinds: `DEADLINES` and `VAT_INVOICE`.

- Life cycle: `DRAFT` to `SUBMITTED` to `APPROVED` or `REJECTED`. An approved set is **never edited**; a change is a new version with its own effective date, and older approved versions are kept so a past date can still be answered.
- **Approval needs**: the reviewing practitioner's name, their professional body registration number, the approval date (not in the future), the SARS or legislative reference, and an approver who is not the proposer.
- State: `TAX_RULES_PENDING_APPROVAL` until a set is approved and in force. Nothing is approved by default.
- `approvedAndInForce(tenant, key, date)` is the question the tax invoice gate asks.
- Permissions: `ACCOUNTANT_TAX_RULES_MANAGE` (propose, submit), `ACCOUNTANT_TAX_RULES_APPROVE` (approve, reject); both partner-only.

---

## 8. Tax invoices and credit notes

`TaxInvoiceRules`, `TaxDocumentService`. **Switched off by default.** A fee note stays a fee note; a tax invoice is a separate document issued from it (one per fee note), copying its lines. A credit note is issued against a tax invoice.

### 8.1 The gate (all four required)

1. The practice has **confirmed it is VAT registered**, and who confirmed it and how (a note is required: 400 `NOTE_REQUIRED`).
2. The practice profile holds a valid VAT number (ten digits starting with 4).
3. A `VAT_INVOICE` rule set is **approved and in force** (section 7).
4. Tax invoices have been switched on.

Switching on with anything missing is refused with the missing items listed (409 `GATE_CLOSED`). Both flags default to false. Nobody is assumed to be VAT registered.

### 8.2 Validation before issue (400 `INVALID_TAX_INVOICE`)

Supplier name, address and VAT number; client name and address (the client's VAT number is only checked when present, since a client need not be registered); date not in the future; description and quantity on every line; lines add up to the fee note subtotal; VAT worked out from the lines matches the fee note within a cent per line; subtotal plus VAT equals the total. **The field list is a reading of the VAT Act's tax invoice requirements and must be confirmed by the practitioner who approves the `VAT_INVOICE` rules.** The R50 and R5,000 thresholds are not coded: every invoice is a full invoice.

Also refused: a fee note that is not in a state that can be invoiced (409 `BAD_FEE_NOTE`), and a second tax invoice for the same fee note (409 `ALREADY_ISSUED`).

### 8.3 Numbering and immutability

`TI-000001` and `CN-000001`: sequential per practice and per type, not reset each year, taken inside the issuing transaction so a failed issue does not burn a number. A database trigger refuses any update or delete of an issued document or its lines. A mistake is corrected with a credit note.

### 8.4 Credit notes (400 `INVALID_CREDIT_NOTE`, `NOT_AN_INVOICE`)

Need a reason. Cannot take back more than is left on the invoice, in amount and in VAT, counting earlier credit notes. **Recorded and numbered but not posted to the ledger** (section 4).

Permissions: `ACCOUNTANT_BILLING_CONFIG` (confirm VAT registration, switch on or off) and `ACCOUNTANT_TAX_INVOICE_ISSUE`, both partner-only. Reading uses `ACCOUNTANT_FINANCE_READ`. Not built: a PDF for tax invoices, emailing them, portal access, and a tax invoice for work that has no fee note.

---

## 9. FICA

### 9.1 Documents

Identity and verification documents are uploaded per client (`ACCOUNTANT_FICA_WRITE`), verified (`ACCOUNTANT_FICA_APPROVE`) and carry an expiry date. A client's FICA can be marked complete only by someone with the approve permission. A daily job emails reminders 30, 7 and 1 days before a document expires.

### 9.2 Structured FICA risk profile (`FicaProfileRules`, V1093)

A profile records **facts**: business type, country (two-letter code), purpose of the relationship, source of funds, whether beneficial owners are confirmed, a screening note, last reviewed, and next review due (default **12 months**, a management default for the compliance officer to confirm). **It never changes a client's rating, blocks anything, or decides who is high risk.**

**PEP per linked person.** One check for each owner, director, trustee or partner linked in section 1.3.

| Status | Meaning | Flag |
|---|---|---|
| `NOT_PEP` | Checked, not a PEP | none |
| `DOMESTIC_PEP` | Domestic politically exposed person | review: individual assessment |
| `FOREIGN_PEP` | Foreign politically exposed person | **high**: senior approval and a source-of-funds check needed |
| `FAMILY_OR_ASSOCIATE` | Family member or close associate | review: individual assessment |
| `UNKNOWN` | Not checked yet | incomplete |

A completed check needs **how** it was checked (`CLIENT_DECLARATION`, `PUBLIC_SOURCES`, `SCREENING_SERVICE`, `OTHER`) and the date; a PEP or associate also needs a note on the position or relationship. Also flagged: missing facts, owners not confirmed for an entity that has them, and an overdue review. The overall line is a suggestion for a person, never a rating.

**No country list is kept in the profile.** The list of high-risk countries belongs to the compliance officer and is part of the versioned risk rules.

Every save, check and review is logged in `acc_fica_profile_events`. Access: `ACCOUNTANT_FICA_PROFILE_READ` and `_WRITE`. The panel shows only for holders of the read permission; nothing appears on the client portal.

### 9.3 Accountable institution

`GET/PUT /fica-settings` records whether the practice has **confirmed it is an accountable institution** under the FIC Act. It starts as *not confirmed*, the profile screen says so, and nothing is switched on or off by it. Setting it needs `ACCOUNTANT_PRACTICE_MANAGE`.

---

## 10. Risk suggestion and versioned risk rules

`ClientRiskRules`, `ClientRiskService`, `RiskRuleRules`, `RiskRuleService`.

### 10.1 The suggestion

A client's risk rating (LOW, MEDIUM, HIGH) is typed in by staff. The system **suggests** one from data the practice already holds, with the reasons. **It never changes a rating.** The Needs attention screen lists clients whose suggestion is higher than the rating set.

Built-in weights, which apply while no rule set is approved (they reproduce the original fixed weights; the three newer factors are 0):

| Factor | Points |
|---|---|
| `FICA_INCOMPLETE` FICA not complete | 3 |
| `DOCUMENT_EXPIRED` | 2 |
| `NO_VERIFIED_DOCUMENTS` | 2 |
| `NO_OWNERSHIP_DOCUMENT` (company, CC, trust, NPO, partnership or foreign entity without a verified beneficial-ownership document) | 2 |
| `NO_TRUST_DEED` (trust without a verified deed) | 1 |
| `FOREIGN_ENTITY` | 2 |
| `NO_TAX_REFERENCE` | 1 |
| `NO_ADDRESS` | 1 |
| `OVERDUE_DEADLINES_SOME` | 1 |
| `OVERDUE_DEADLINES_MANY` (three or more) | 2 |
| `PEP_FOREIGN` | 0 until a rule set sets it |
| `PEP_DOMESTIC_OR_ASSOCIATE` | 0 until a rule set sets it |
| `HIGH_RISK_COUNTRY` | 0 until a rule set sets it |

**Medium from 3 points, High from 6** (also set per rule set). These are management defaults for the compliance officer to confirm, **not a FICA methodology**. A LOW suggestion is not a clearance, and the screen says so.

### 10.2 Versioned rule sets (V1094)

- Numbered versions with an effective date and a summary of what changed. Each holds points (0 to 10) for every factor, the Medium and High thresholds, and the practice's high-risk country list (starts empty; the officer decides).
- Life cycle `DRAFT`, `SUBMITTED`, `APPROVED` or `REJECTED`. The approved set in force on a date is the one with the latest effective date on or before it. With none approved, the state reads `RISK_RULES_PENDING_APPROVAL` and the built-in weights apply.
- **A rule set cannot be approved until a compliance officer is named** (`acc_risk_settings`). If the officer is linked to a user, only that user can approve. The proposer cannot approve. The officer's name is stamped on each approval. Every step is logged with who and when.
- Permissions: `ACCOUNTANT_RISK_RULES_MANAGE` (propose, submit, name the officer), `ACCOUNTANT_RISK_RULES_APPROVE` (approve, reject).

### 10.3 Recorded assessments

Someone with `ACCOUNTANT_FICA_PROFILE_WRITE` can record today's suggestion for a client. The record keeps the score, the factors, the client's rating at the time and the **rule version used**. A database trigger refuses any edit or delete. When the rules change, old records are not touched; the client panel marks them "the rules have changed since" so a new one can be recorded. The client's own rating is still only changed by staff.

### 10.4 PEP and country visibility

PEP and country factors count **only for callers holding `ACCOUNTANT_FICA_PROFILE_READ`**. Everyone else, and the practice attention list, get the suggestion without them.

---

## 11. Workpapers

`WorkpaperReviewRules`, `AccWorkpaperService`. Folders per client and year; versioned files; soft delete and restore; an audit log of every action.

Status flow: `DRAFT` to `PREPARED` to `REVIEWED` to `SIGNED_OFF`.

| Rule | Detail |
|---|---|
| Preparer cannot review or sign off | 403 `SEGREGATION_OF_DUTIES` |
| One-person practice | If nobody else holds the needed permission, the same person may do it with a reason of 10 to 300 characters; the audit log records "same person, no one else available" and the server logs a warning |
| Sign-off permission | Signing off, and reopening a signed-off file, need `ACCOUNTANT_SIGNOFF` |
| Review permission | Marking reviewed needs `ACCOUNTANT_WORKPAPER_REVIEW`, checked in the status endpoint |
| Reasons | Sending a reviewed or signed-off file back to draft needs a reason. Sending a prepared file back does not |
| Lock | A signed-off file cannot be deleted, and a same-named upload cannot supersede it, until it is reopened (409 `FILE_LOCKED`) |
| Audit text | Says what changed (`REVIEWED -> SIGNED_OFF`, the reason, uploads as "Version 2"); `note` column from V1081 |
| Old files | A file with no recorded preparer is not blocked, the same carve-out journals use |

Not built: review notes and clearance, version comparison, templates, cross-references.

---

## 12. Document requests and checklist

### 12.1 Requests

A request asks a client for documents or information, with a due date and a status `PENDING`, `PARTIAL`, `COMPLETE` or `CANCELLED`. The client is emailed and can submit through the portal. A request completed after its due date counts as a late completion.

### 12.2 Checklist (`DocumentChecklistRules`)

For a client and a financial year, a starting list of documents a practice usually needs, by client type: businesses (bank statements, invoices, payroll, loans, assets, last year's statements), individuals (IRP5, medical aid, retirement, investment certificates, rental, logbook, donations), trusts (trust deed, resolutions, distributions), NPOs (constitution, donation records), and VAT returns when the client has a VAT number.

- A line is `RECEIVED` when a file in that year's workpaper folders has a matching name, or a request naming it was completed; `REQUESTED` when an open request names it; otherwise `MISSING`.
- **Matching uses keywords in file names and request wording only; nothing reads inside a document.** Reading contents (OCR or an AI model) would send client documents to a provider and needs a provider, privacy and cost decision first.
- One button creates a normal document request listing the missing lines, with an optional due date (not in the past). It goes through the existing request service, so the client is emailed as for any request.
- The lists are built into the code and are **a starting point, not advice**; practice-editable lists are the next step.
- The default year is the latest financial year that has ended for the client's year end.

---

## 13. Recurring services

`ServiceScheduleRules`, `ServiceScheduleService`. Service types: `BOOKKEEPING`, `VAT_RETURNS`, `PAYROLL`, `ANNUAL_FINANCIAL_STATEMENTS`, `TAX_RETURNS`, `ADVISORY`, `OTHER`. Frequencies: `MONTHLY`, `QUARTERLY`, `ANNUALLY`.

A daily job makes the runs that have come due. **Creating a run bills nothing.** Billing a run is a separate step needing `ACCOUNTANT_BILLING_WRITE`. The fee is as set on the schedule with **no VAT added**; the VAT treatment is an open decision.

---

## 14. Practice intelligence

### 14.1 Needs attention (`PracticeAttentionRules`)

Read-only, limited to clients the caller may see. These thresholds are management defaults, not SARS rules.

| Section | Rule |
|---|---|
| Deadlines at risk | Overdue is critical. Due within **14 days** is at risk if the client has overdue document requests or FICA not complete, otherwise due soon |
| Clients late with documents | Open requests past due, or two or more completed late in 12 months, with the late percentage |
| FICA gaps | FICA not complete, or an expired document |
| People with too much on | 3 or more overdue deadlines, or 25 or more deadlines and service runs in 30 days, or 190 or more hours in 30 days |
| Unbilled work over 60 days | The 61-90 and over-90 day buckets |
| Billing well below time spent | Last 90 days, billed under **70%** of standard value, standard value at least R1 000 |
| Recurring fees to bill | Runs due on active schedules, ready now and in the next 30 days |
| Risk suggestion above the rating | Clients whose suggestion is higher than the set rating, worst first |

### 14.2 Trends (`AttentionTrendRules`, V1087)

One row per practice per day of eight counts (overdue deadlines, deadlines in the next 14 days, clients late with documents, clients with a FICA gap, unbilled work, unbilled work over 60 days, overdue debtors, recurring runs waiting). Captured daily at 05:55 SAST; twice in a day replaces that day's row. The screen shows seven as trends. **Every measure is lower-is-better**, so a falling line reads Improving. A series starting at zero has no percentage; fewer than two days reads "not enough history yet". There is **no back-fill**: trends begin on the first run after deployment. Counts are practice-wide totals, so only people who see all clients get them (others get `hidden: true`). Window options: 30 days, 90 days, 6 months, 12 months.

### 14.3 Workload and WIP

Workload per person (deadlines, service runs, hours), work-in-progress ageing (0-30, 31-60, 61-90, over 90 days) and profitability (billed versus standard value) come from time entries, fee notes and schedules. `WipRules` holds the ageing arithmetic.

---

## 15. Usage metering

`UsageRules`, `UsageService`. **Measures only; nothing is limited, warned about or invoiced**, because the module pricing tiers are not final. Daily at 05:58 SAST, one row per practice with Accountant data: active clients, staff using the module (active users holding any `ACCOUNTANT_` permission), client portal users, branches, fee notes, tax documents and document requests this month, documents stored, and storage in bytes.

The monthly view shows point-in-time things (clients, staff, portal users, documents, storage) at their **highest in the month**, since that is what a seat or tier would have had to cover, and things done in the month (fee notes, tax documents, requests) as the month's last figure. Needs `ACCOUNTANT_PRACTICE_MANAGE`; counts only, no client details.

---

## 16. Client portal

A separate login for the practice's clients, with its own authority `PORTAL_USER`.

- **Register and login are public and rate limited**: registration 5 per hour, login 10 per 10 minutes (`RateLimitFilter`).
- **Invitation.** Staff with `ACCOUNTANT_PORTAL_MANAGE` invite a client contact by email, which creates an **access grant** (`acc_portal_access_grants`) with an invite token. Grants can be listed (pending, active, revoked) and revoked.
- **Registration** is by invite token, with a full name and a password of at least 8 characters. The portal identity is the **invited email address**. Refused: an unknown token (400 `INVALID_INVITE`), an expired or already used token (400 `INVITE_EXPIRED`), and an email that already has a portal account (409 `ACCOUNT_EXISTS`: log in and accept the new invite instead).
- **A second invite for an existing account** is accepted while logged in (`POST /portal/invites/accept`). It is refused if the invite was sent to a different email from the logged-in account (403 `EMAIL_MISMATCH`).
- A portal user sees only clients on an **active grant**; a client without a grant is refused (403 `NO_PORTAL_ACCESS`).
- A portal user can see: the clients they have access to, fee note history and a fee note PDF, FICA documents (list, upload, download), document requests (list and submit), and past and upcoming tax deadlines. A FICA upload is limited to **10 MB** and to PDF, JPG, PNG or Word files, with a document type (`ID_COPY`, `PROOF_OF_ADDRESS`, `BENEFICIAL_OWNERSHIP`, `COMPANY_DOCUMENTS`, `TRUST_DEED`, `OTHER`). **Submitting a document request signals staff to review it; it does not mark it complete.**
- **Every portal read is scoped to the grant's tenant and the client**, not just the client id. A client belonging to another tenant is treated as not found.
- Not shown on the portal: tax invoices, the FICA risk profile, PEP checks and risk assessments.
- Portal paths are excluded from module entitlement checks (`ModuleEntitlementPaths`) because the portal user has no staff entitlement.

---

## 17. Scheduled jobs

All run in the `Africa/Johannesburg` time zone. Each job handles one practice's failure without stopping the others.

| Time (SAST) | Job | Class | What it does |
|---|---|---|---|
| 05:45 | Service schedule runs | `ServiceScheduleScheduler` | Creates runs that have come due. Bills nothing |
| 05:55 | Attention snapshot | `AttentionSnapshotScheduler` | Records the Needs-attention counts per practice |
| 05:58 | Usage snapshot | `UsageSnapshotScheduler` | Records the usage meters per practice |
| 06:00 | Deadlines | `AccountantScheduler.processDeadlines` | Marks overdue deadlines; sends 30, 7 and 1 day reminders |
| 06:15 | TCS PIN reminders | `AccountantScheduler.processTcsPinReminders` | 30, 7 and 1 day reminders before a client's TCS PIN expires |
| 06:45 | FICA document reminders | `AccountantScheduler.processFicaDocumentReminders` | 30, 7 and 1 day reminders before a FICA document expires |
| 07:00 | Overdue fee notes | `AccountantScheduler.processOverdueFeeNotes` | Marks sent fee notes past due as `OVERDUE` |
