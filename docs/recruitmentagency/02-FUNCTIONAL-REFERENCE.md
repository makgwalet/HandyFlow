# Recruitment Agency: functional reference

Every business rule the module enforces, by feature. Rules are enforced on the server; the screens only help. Where a rule lives in a pure class it is named so it can be found and tested. Phase numbers refer to `RECRUITMENT-AGENCY-CHANGELOG.md`.

## 1. Agency profile and settings (Phase 0, 1A, 5c)

| Setting | Meaning |
|---|---|
| Agency name, registration number, email, phone, address, logo | Printed on invoices and emails. **Email is where the agency receives notices**: candidate applications, interview declines, client feedback |
| Default placement fee % | Last fallback for fees (default 15.00) |
| PEA registration number | Private employment agency registration under the Employment Services Act. Roles warn when missing; advert text shows it |
| Require valid consent to submit | Off by default. When on, submitting a candidate without valid consent is refused (`CONSENT_REQUIRED`) |
| Require an agreement in force | Off by default. When on, submitting for a client without an agreement in force is refused (`AGREEMENT_REQUIRED`) |

## 2. Clients (Phase 5a, 1A)

- A client has trading name, registration/VAT details, contact fields, address, what the business does, size, preferred contact method, account owner (typed in), optional fee % override and guarantee days, status active/inactive/deleted.
- **Contacts**: any number; role in hiring (hiring manager, HR, finance, decision maker); one main contact; who receives invoices.
- **Activity log**: calls, emails, meetings, notes; with whom; who logged; optional follow-up date. Added to, never edited. A follow-up is due when the latest entry asked for one and its date has come.
- **Overview figures** (`RecAgencyClientScorecardMath`): roles open and filled, fill rate, average days to fill, submissions, reach-interview rate, placements, guarantee failures, billed, collected, outstanding, average days to pay, reasons candidates were turned down, and plain-language signals (going well / keep an eye on / needs action). Interview, offer and placement counts come from **stage history**, not the current stage. Fall-out and fit signals only appear with enough data (4 placements, 5 submissions). A client is "new" until it has a placement or is a few months old.
- **Placements tab**: everyone put forward to the client with stage, offered salary, fee, placed date, guarantee end, and invoice (number, status, still owed = total − credit notes − payments, never below zero). Erased candidates show as "Removed candidate".

## 3. Agreements (Phase 1A, 4) — `RecAgencyAgreementRules`

| Item | Rule |
|---|---|
| Types | `TERMS_OF_BUSINESS`, `RETAINER`, `EXCLUSIVE_MANDATE`, `CONTINGENT_MANDATE` |
| Content | Fee %, guarantee days, payment terms (days), exclusivity, replacement terms, start/end dates, who signed |
| Lifecycle | Draft → **Activate** (editing locks) → **Terminate** (reason required) |
| In force | Active **and** today within its dates |
| Signed copy | Upload, replace, open; stored as Evidence; manage to upload, read to open |
| Effect | Fee %, guarantee days and invoice payment terms come from the agreement in force (see 8) |

## 4. Roles (requisitions) (Phase 5c, 2B, 4)

- **Status**: `OPEN`, `ON_HOLD`, `FILLED`, `CANCELLED`. Marking filled needs OPEN or ON_HOLD.
- **Brief**: type (permanent, contract with months, temporary), positions, start and closing dates, town, province, on-site/hybrid/remote, hours, reports to, duties, requirements, must-have and nice-to-have skills, years, qualification, pay range per month/year/hour, probation, benefits, hiring contact, internal notes, fair-hiring section (equity plan, inherent requirements, non-citizens considered, checks the client will run).
- **Completeness**: ten items candidates ask about, live score and list of what is missing.
- **Wording check** (`RecAgencyAdvertRules`): *blocking* wording (only affirmative-action candidates, naming a race, gender, age limits, marital status, pregnancy, religion, HIV, "able-bodied", fees charged to candidates) and *warnings* (age hints, gendered titles, fitness wording, citizens only, native speakers, asking for ID numbers). A role with blocking wording is **not saved** unless the person ticks that they checked it; who confirmed and when is stored. Quick create/edit calls refuse flagged title/description outright.
- **Advert text** is generated from the brief: no client name, no pay, equity statement, registration number, "we never charge candidates a fee".
- **Candidate visibility** (Phase 2B): off by default; a role must be OPEN and have candidate text to be shown. Candidates see title, location, type and the text only.
- **Replacement role**: created from a failed placement (one per failed placement), marked as the replacement.

## 5. Candidates (Phase 5b, 5d, 6a, 6b, 6f, 7c)

### Profile
Contact, town/province, years of experience, highest qualification, notice period, expected pay per month, right to work (with permit end date when a work permit), willing to relocate, summary, skills, notes, CV. Completeness bar names what is missing.

**Warnings** (information only, never block): no right to work, permit expired or ending within 90 days.

**Never collected**: ID number, date of birth, race, gender, marital status.

### Skills
Stored as a comma list, tidied (trimmed, no repeats ignoring case, 40 characters and 40 skills at most). Search keys are built on every save (`RecAgencySkills`): each whole skill and each word, with synonyms folded (JS/JavaScript, Postgres/PostgreSQL, Customer Service/Support, Code 14/EC, PrDP/Professional Driving Permit, forklift licence/operator…). "Java" finds "Java 17" but not "JavaScript"; "MSSQL" is not "SQL". Candidates saved before V1074 get keys from a start-up backfill.

### Pool (`CandidatePoolFilter`)
| View | Contains |
|---|---|
| Available (default) | Active and not in a live process |
| In process | A live application or a submission at a client |
| Placed | Placed |
| Do not contact | Only shown when someone is in it |
| Everyone | All except erased (erased are never listed) |

Sorts (fixed list): recently updated, newest, name A–Z, most experience. Pages of 24 (server maximum 100). Filters: up to 3 skills (all needed), town, province, can start, right to work, at least N years, has a CV. Invalid filter values are refused. Saved searches are shared by the agency (50 maximum, names unique ignoring case, 60 characters).

### Best matches for a role (`RecAgencyMatchMath`, `RecAgencyQualifications`)
Compares the 2,000 most recently updated active candidates not already on the role. Score out of 100, **counting only what the role asks about**:

| Factor | Points |
|---|---|
| Must-have skills | 45 |
| Nice-to-have skills | 10 |
| Years of experience | 15 |
| Location (town full, province 80%, willing to relocate 50%, remote full) | 15 |
| Start date vs notice period | 10 |
| Pay vs the role's maximum (per month) | 5 |
| Minimum qualification (level 1 matric … 7 doctorate; meets = full, one below = half) | 10, only when the role has one |

Each score comes with plain reasons. Warnings sit beside the score: needs permit, permit expired/ending, location or notice not recorded, expects more than the role pays, qualification unreadable. No age, gender, race or similar exists in the data. Do-not-contact, placed and erased people are never suggested. Weights are a first guess to tune on real placements.

### CV handling
- Upload/replace PDF or Word, 10 MB; each upload and each opening is logged in `reca_cv_access_log`.
- **Read CV for details** (`RecAgencyCvReader`, `RecruitmentAgencyCvTextExtractor`): PDF, .docx, .doc with real text, first 15 pages. Suggests name, email, phone, profile link, town/province, highest qualification, years, skills, current job title and employer. Nothing saves by itself: the recruiter reviews in the normal form. Scans and password-protected files give a plain message (no OCR). Counts as an opening (needs `RECRUITMENTAGENCY_CV`).

## 6. Consent (Phase 1A, 2A) — `RecAgencyConsentRules`

| Item | Rule |
|---|---|
| Purposes | `TALENT_DATABASE` (keep details), `SUBMISSION_TO_CLIENTS` |
| Sources | `WRITTEN`, `EMAIL`, `VERBAL`, `ONLINE` |
| Validity | End date default 24 months, maximum 60 |
| Wording | Statement version `2026-12a` is stored with each record |
| Immutability | Never edited; **withdrawn** with a reason |
| Valid | Not withdrawn and not expired |
| Do not contact | Candidates marked so can never be submitted, invited, booked, emailed or texted |

## 7. Applications (Phase 1B, 2B) — `RecAgencyApplicationRules`

Stages `APPLIED → SCREENING → SHORTLISTED`, plus `SUBMITTED`, `REJECTED`, `WITHDRAWN` (final).

| From | May move to |
|---|---|
| APPLIED | SCREENING, REJECTED, WITHDRAWN |
| SCREENING | SHORTLISTED, REJECTED, WITHDRAWN |
| SHORTLISTED | SCREENING, REJECTED, WITHDRAWN (submitting is its own action) |

Sources: `REFERRAL`, `LINKEDIN`, `JOB_BOARD`, `DATABASE`, `PORTAL`, `OTHER`. Screening keeps a 1–5 score and notes. **Rejecting needs a reason.** One application per candidate per role. Only a shortlisted candidate can be submitted; the same consent and agreement checks as a direct submission run, and if they refuse, the application stays shortlisted. The older direct-submit route still works ("skip screening"). Candidates may withdraw their own application until finished. Candidates apply only with valid "keep my details" consent, to an open and shown role, not do-not-contact, no earlier application (`RecCandidateApplyRules`).

## 8. Submission, placement and fee (Phase 0, 1A, 1C) — `RecAgencySubmissionRules`, `RecAgencyPlacementRules`, `RecAgencyFeeRules`

### Evidence kept at submission
Which consent, agreement and CV version were in place, who submitted, when. Recorded even when the checks are off.

### Placement stages
| Stage | Notes |
|---|---|
| `SUBMITTED` → `CLIENT_REVIEW` → `CLIENT_INTERVIEW` → `OFFERED` | Hand moves |
| `REJECTED_BY_CLIENT`, `WITHDRAWN`, `CANDIDATE_DECLINED` | Hand moves to a terminal stage |
| `PLACED` | **Only** via *Mark placed*; needs offered salary |
| `FAILED_GUARANTEE`, `COMPLETED` | Set by *Fail guarantee* and the guarantee sweep |

Finished placements cannot move. Mark placed: one placement per press (row lock), once only, role must be OPEN or ON_HOLD, the fee % used and its source are stored on the placement. Stage history is recorded for every change.

### Fee resolution
1. Client agreement in force → fee %, guarantee days
2. Else the client's own rate
3. Else the agency default

Source stored as `AGREEMENT`, `CLIENT`, `AGENCY_DEFAULT` or `REPLACEMENT`. **Replacement placements carry no fee and cannot be invoiced**; they get their own guarantee. Fee = offered salary × percentage. VAT from the platform's `VatRateProvider` (not hard-coded).

### Guarantee
End date = placement date + guarantee days (counts from the **placement date**, not the candidate's start date: known gap). Daily sweep marks completed placements. *Fail guarantee* sets the stage, flags the invoice "credit note needed", and offers **Open replacement search**.

## 9. Interviews (Phase 6d, 6h, 6k, 8b) — `RecAgencyInterviewRules`, `RecAgencyInterviewInvite`, `RecAgencyInterviewResultRules`

| Item | Rule |
|---|---|
| Booking | Candidate already being considered or submitted for the role; date/time (past refused, 15 min grace); length 15 min–8 h; kind phone/video/in person; link, number or address; interviewer; round (default 1) |
| Clash | Overlap with the same person's other interview saves with a warning naming the other role; back-to-back is not a clash |
| Status | `SCHEDULED`; `DONE`, `CANCELLED`, `NO_SHOW` (optional note); only a booked interview can change; moving clears the candidate's answer and the reminder |
| Invite email | From the agency name, replies to the agency email, `.ics` attached; role, South African time, length, how, who; never the client. Moves reuse the same calendar id with a higher sequence; cancel sends a cancellation (only if invited earlier) |
| Reminder | Hourly sweep, sends 07:00–20:00 SAST only: booked, invited, 2–24 h away, invite older than 3 h, no reminder yet |
| Reply link | "Confirm or decline" button in every email; page needs no login; GET changes nothing; POST answers; answer changeable until start; each answer is logged; **a decline emails the agency**; interview not changed automatically |
| SMS | **Send text** by hand only; BulkSMS if `sms.enabled=true`, else logged only; noted in the message log |
| Result | After DONE: overall rating 1–5, recommendation `STRONG_YES`/`YES`/`MAYBE`/`NO`, optional 1–5 score per criterion (up to 12, stored as text lines `score|name`), average shown; only for DONE interviews; invalid result stops marking done (nothing half saved) |
| Message log | Notes of calls, emails, WhatsApp, SMS; direction in/out; optional role; added to, never edited |

## 10. Assessments (Phase 8a) — `RecAgencyAssessmentRules`

Kinds: skills test, psychometric, reference check, qualification check, criminal record check, credit check, medical, other. Fields: title, provider/referee, date, status pending or completed, result `PASS`/`FAIL`/`INCONCLUSIVE` (only when completed), score and maximum (percentage shown), notes, role. Result file (pdf, doc, docx, png, jpg, jpeg, 10 MB) as Evidence. Edited if wrong, **never deleted**. Reading and file access need candidate read; writing needs manage. A fail does nothing automatically.

## 11. Client feedback (Phase 8c) — `RecAgencyClientFeedbackRules`

Verdict `PROCEED`/`HOLD`/`REJECT`, optional rating 1–5, comment up to 1,000 characters (**REJECT needs a comment**), who at the client. Two sources: `CLIENT_PORTAL` (the client, emails the agency) and `RECRUITER` (recorded from a call or email, optionally tied to one interview of that candidate on that role). Append-only. Does not move or reject anyone.

## 12. Candidate history (Phase 8d) — `RecAgencyTimelineRules`

One read-only timeline from candidate, applications (with rejection reason), placement stage history, interviews (booked, candidate reply, result), assessments, messages and client feedback. Newest first, capped at 300 events with the total reported. Long text shortened to 300 characters. Needs candidate read.

## 13. Billing (Phase 0, 1C, 3, 4) — `RecAgencyPaymentRules`, `RecAgencyCreditNoteRules`, `RecAgencyRefundRules`

| Item | Rule |
|---|---|
| Invoice | One per placement (database unique); statuses `DRAFT`, `SENT`, `PARTIAL`, `PAID`, `OVERDUE`, `CREDITED`; due date from the agreement's payment terms (30 days if none) unless chosen; numbers per client from a tenant sequence |
| Payment | Invoice must be sent; no overpayment; none while a credit note is pending; row lock; **idempotency key** (repeat = no second payment); a bank account must be chosen (auto when only one) or the journal cannot post |
| Credit note | Part or full, reason required, VAT pro rata, on any invoice not fully credited (including drafts); numbers `RCN00001`…; clears "credit note needed"; posts the reverse journal; paid invoice credited → "refund due" |
| Refund | Methods `EFT`, `CARD`, `CASH`, `OTHER`; amount cannot exceed what is due; tracked as `refunded_amount`; journal receivables up, bank down; **records a refund you paid, does not pay it** |
| Ledger | Revenue and VAT on invoice generation; payment, credit note and refund journals; problems go to Accounting's posting-problems queue; account codes 1100, 4000, 2100 are used |

## 14. Temp staffing (Phase 7a–7g) — `RecAgencyTempRules`, `RecAgencyPublicHolidays`, `RecAgencyTimesheet`

### Assignment
Candidate placed with a client; role; start; optional end; **pay rate** and **bill rate** per hour (bill ≥ pay > 0, maximum R10,000); overtime threshold per week (default 45); overtime multipliers pay and bill (default 1.5, range 1–3); **Sunday** and **public holiday** multipliers pay and bill (1–3; new assignments default 1.5 and 2; older assignments keep 1). One live assignment per candidate at a time; erased or do-not-contact candidates cannot be placed.

### Timesheet
Monday–Sunday, hours per day in quarter hours (0–24). Hours before start or after end are refused. Only started weeks. One per assignment per week. Lifecycle `DRAFT → SUBMITTED → APPROVED` or `REJECTED` (sent back with a reason; correcting makes it a draft). Submitted and approved are locked; a week with no hours cannot be submitted.

### Pay calculation
Normal-day hours up to the threshold are regular, above are overtime. **Sunday hours** at the Sunday multiplier, **public-holiday hours** at the holiday multiplier (a holiday on a Sunday counts as a holiday). Sunday and holiday hours do **not** count towards the overtime threshold. Public holidays are built in (fixed holidays, Good Friday, Family Day, the Monday after a Sunday holiday); one-off declared holidays use the per-day holiday tick. Pay = regular × rate + overtime × rate × pay multiplier + premium hours × rate × premium; bill likewise; rounded to the cent; **frozen at approval**.

### Client sign-off
The client confirms or disputes in its portal (dispute needs a comment). The client sees hours, never rates or amounts. A **disputed week cannot be approved**; changing or resubmitting clears the answer. A confirmation is evidence, not a requirement.

### Approval, invoicing, export
Approve or send back needs Billing manage. **Invoice** puts every approved unbilled week of a client on one draft invoice (weeks locked and stamped, billed once). A credit note does not put weeks back. **Timesheet schedule (PDF)** per temp invoice. **Payroll export** CSV (UTF-8 BOM, CRLF; cells starting `=+-@` defused; one year at most; needs Billing manage) gives gross pay before PAYE/UIF.

## 15. Erasure (Phase 4) — `RecAgencyErasureRules`

Candidate requests erasure in the portal (or the agency raises it). Statuses `PENDING`, `COMPLETED`, `REFUSED` (reason shown to the candidate). Erasing is **blocked** while the candidate has open applications or placements in progress. On completion: name, contact details, skills, notes and CV removed; agreements and consents withdrawn; portal login ended; interview notes and location, message log, assessment details, ratings and scores, feedback comments and ratings cleared; placements and invoices stay as "Erased candidate". Erasure does not search other modules or backups.

## 16. Dashboard, pipeline, reports (Phase 3) — `RecAgencyReportMath`

**Needs your attention**: overdue invoices, credit notes needed, guarantees ending within 14 days, applications waiting to be screened, roles quiet for 14 days, agreements and consents ending within 30 days, failed guarantees without a replacement, interviews in the next 7 days.

**Pipeline**: To screen, Screening, Shortlisted, Submitted, Client review, Interview, Offered; oldest first, days in stage, warning when no valid consent.

**Reports** (`/reports/{type}` and `/csv`): `funnel`, `sources`, `time-to-fill`, `placements`, `billing-by-client`, `guarantees`, `receivables` (ageing buckets: Not yet due, 1–30, 31–60, 61–90, over 90 days late), `compliance`. Computed in memory per request (fine for a few thousand records).
