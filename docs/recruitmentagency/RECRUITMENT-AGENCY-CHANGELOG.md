# Recruitment Agency – changelog

## Hardening patch (2026-12-02) – migration V1057

Fixes audit findings F1, F2, F3, F4, F6, F8, F9, F11 (see RECRUITMENT-AGENCY-AUDIT-2026-12-02.md).

| Area | Change |
|---|---|
| Permissions | All 32 endpoints use RECRUITMENTAGENCY_* permissions (none use USER_*). New: CANDIDATE_READ, CV, PLACEMENT_MANAGE, BILLING_MANAGE, AUDIT. Granted to MANAGE/ADMIN roles and templates by V1057 (AUDIT: ADMIN only). |
| Stage control | Advance accepts only SUBMITTED, CLIENT_REVIEW, CLIENT_INTERVIEW, OFFERED. PLACED only via Mark placed. Finished placements cannot move. |
| Placing | One placement per press (row lock), once only, role must be OPEN/ON_HOLD, the fee % actually used is stored on the placement. |
| Payments | Invoice must be sent, no overpayment, no payment while a credit note is pending, row lock, idempotency key (repeat = no second payment), journal keyed on the payment. |
| Versions | Optimistic-lock `version` on requisitions, candidates, placements, invoices. |
| Portal | Internal notes are never sent to clients. |
| CVs | Download needs RECRUITMENTAGENCY_CV, uses the scoped evidence download, real filename and type, nosniff header; every upload/download is logged (`reca_cv_access_log`), readable at GET /candidates/{id}/cv-access (AUDIT). |
| Scheduler | Guarantee sweep runs on one instance only (lease), one transaction per company, one company failing no longer stops the rest. |
| Frontend | Stage dropdown matches the rules, errors shown, Record payment only when payable, payment form sends a key. |

Not changed: F5 (ledger failures swallowed), F7 (claim/credit-note process), F10, F13, F14-F18; guarantee end date still counts from the placement date.

Next free migration: V1063 (V1058 and V1059 are the module tiles, V1060 is Phase 1A, V1061 is Phase 1B, V1062 is Phase 1C).

## Phase 1A (2026-12-02) – migration V1060

Client agreements, candidate consent records, and evidence kept at submission (audit engines 3, 12 and part of 24).

| Area | Change |
|---|---|
| Agreements | Per client: type (terms of business, retainer, exclusive or contingent mandate), fee %, guarantee days, payment terms, exclusivity, replacement terms, dates, who signed. Draft, then Activate (editing locks), then Terminate with a reason. "In force" = active and inside its dates. |
| Consent | Per candidate: what was agreed (keep details / send to clients), how it was given, date, end date (default 24 months, maximum 60), reference, who recorded it, the wording version shown. Never edited, only withdrawn with a reason. |
| Submission check | Two agency settings, both OFF by default: require valid consent to submit, require an agreement in force. When on, a submission without them is refused (CONSENT_REQUIRED, AGREEMENT_REQUIRED). Do-not-contact candidates can never be submitted. |
| Evidence | Each placement keeps the consent, agreement and CV that were in place when the candidate was submitted, who submitted and when. Recorded even when the checks are off. |
| Screens | Client: Agreements tab. Candidate pool: Consent button. Agency profile: the two settings. Placement list: consent and agreement shown at submission. |

Not yet: agreement fee/guarantee do not yet drive the fee calculation (client override or agency default still decides); signed agreement file upload; candidate self-service consent (needs the candidate portal); consent expiry reminders; duplicate candidate detection.

## Phase 1B (2026-12-02) – migration V1061

Candidate and application split (audit section 2): being considered for a role is now its own record, before anything goes to the client.

| Area | Change |
|---|---|
| Applications | A candidate is added to a role (from the pool, with where they came from), then moves APPLIED, SCREENING, SHORTLISTED. Screening keeps a 1 to 5 score and notes. Rejecting needs a reason; withdrawing does not. SUBMITTED, REJECTED and WITHDRAWN are final. One application per candidate per role. |
| Submitting | Only a shortlisted candidate can be submitted. It runs the same consent and agreement checks as a direct submission and creates the placement, linked back to the application. If the checks refuse, the application stays shortlisted. |
| Direct submit | The old "submit directly" route still works (shown as "skip screening") so nothing live breaks. |
| Screens | Role view: "Being considered" list above "Submitted to the client". |

Not yet: stage history for applications (only the current stage, score, notes and rejection reason are kept), a closing sweep when a role is filled (other open applications stay open until someone closes them), a direct submission made for a candidate who has an open application does not update that application, candidate self-apply (needs the candidate portal), duplicate detection, matching and search beyond name and skills.

## Phase 1C (2026-12-02) – migration V1062

Fee engine and credit notes.

- A placement's fee % and guarantee days now come from the client agreement in force first, then the client's own rate, then the agency default. The source is stored on the placement and shown on the placement row.
- Credit notes against placement-fee invoices (any invoice that is not already fully credited, including drafts, since revenue is posted when the invoice is generated). Part or full credit, with a reason; VAT is credited pro rata. Numbers RCN00001 onward.
- Issuing a credit note reduces the invoice balance, clears the "credit note needed" flag set by a guarantee failure, sets status CREDITED when fully credited, and posts the reverse journal (debit revenue and VAT output, credit receivables).
- Crediting an invoice that was already paid shows "refund due to client".
- Endpoints: GET/POST /api/v1/recruitment-agency/invoices/{id}/credit-notes (issue needs RECRUITMENTAGENCY_BILLING_MANAGE or ADMIN).

Not built yet: replacement search after a guarantee failure, paying a refund out, uploading the signed agreement, payment terms driving the invoice due date, ledger posting failures being swallowed in the older invoice and payment code.

## Phase 2A (2026-12-02) – migration V1063

Candidate portal.

- The agency invites a candidate from the candidate card ("Portal"). The invite goes to the email on the candidate's record, lasts 7 days, and only that address can accept it. One live invite per candidate. Do-not-contact candidates cannot be invited. Access can be removed at any time.
- The candidate signs up from the emailed link (or, if they already have a portal login, signs in and accepts), then signs in at /recruitment-agency/candidate-portal/login.
- In the portal a candidate can: update phone, title, employer and skills (not name, email or the agency's notes); agree to or withdraw "keep my details" and "send my details to clients" (recorded with source ONLINE and the wording version shown); see their applications as plain statuses (Under review, Put forward to the employer, Not progressed, Withdrawn) with no scores, notes or client names; and download their data as a file.
- Every portal call is tied to the signed-in person's own active access, so one candidate cannot reach another's record, and a candidate cannot withdraw a consent that is not theirs.
- Sign-up is rate limited (5 per hour per address range, same as the client portal).

Not built: candidates applying to open roles themselves (needs a decision on publishing roles), uploading or replacing their own CV, a deletion-request workflow (today they withdraw consent and ask the agency), password reset for portal logins (see the shared portal login).

## Phase 2B (2026-12-02) – migration V1064

Candidates apply for roles from their portal.

- Decision taken without waiting: roles are shown only to candidates already invited to the portal, never on a public page. Easy to widen later.
- On each role, a "Candidates" button sets whether it is shown and the short text candidates read. A role must be open and have that text to be shown. Candidates see title, location, type and that text only: never the client, salary, or the agency's own description and notes. Off by default.
- Candidates see "Open roles" in the portal and can apply. Applying needs a valid "keep my details" agreement, an open and shown role, a candidate who is not do-not-contact, and no earlier application. The application enters the screening pipeline as APPLIED with source PORTAL.
- Candidates can withdraw their own application until it is finished.
- Endpoints: GET/PUT /requisitions/{id}/candidate-visibility (agency); GET /portal/candidate/{grant}/roles, POST .../roles/{id}/apply, POST .../applications/{id}/withdraw (candidate).

Not built: a public job board, candidates uploading a CV when applying, email alerts for new roles, telling the agency by email when a candidate applies.

## Phase 2C (2026-12-02) – no migration

Emails when a candidate applies through the portal: one to the agency (at the email address on the agency profile, so set it under the agency profile) and a confirmation to the candidate. A mail problem never undoes the application.

Next free migration: V1065.


## Phase 3 (2026-12-02) – no migration

The module is now laid out the way an agency works through a day: what needs attention, who is in play, what money is owed, and the numbers. Before this it was two tabs (clients, candidates) with everything hidden inside a client.

| Area | Change |
|---|---|
| Navigation | The page is now sections in the sidebar: Dashboard, Pipeline, Roles, Candidates, Clients, Billing, Reports, Agency settings. Each is its own address (`/recruitment-agency/<section>`); an open role is `roles?role=<id>`, an open client is `clients?client=<id>`. |
| Dashboard | A "Needs your attention" list (overdue invoices, credit notes needed, guarantees ending within 2 weeks, applications waiting to be screened, roles quiet for 2 weeks, agreements and candidate consents ending within 30 days), each linking to where it is dealt with, then tiles for work, money and compliance. |
| Pipeline | Every candidate in play across all clients in one board: To screen, Screening, Shortlisted, Submitted, Client review, Interview, Offered. Oldest first, days in stage shown, warning when there is no valid consent. Opening a card opens the role. |
| Roles | Every role across every client with status filter and search; applications, with-client and placed counts; days open. |
| Billing | Every invoice across clients (owed, overdue, credit note needed, drafts, paid, all) with Send, Record payment and Credit note in place. |
| Reports | Eight reports: application funnel, where placements come from, time to fill, placements and fees, billing by client, guarantee watch, money owed (ageing), compliance exceptions. Date presets and range where it makes sense; totals row; CSV download (spreadsheet formulas are defused). |
| Settings | Agency profile and submission settings now live in their own section instead of a pop-up. |
| Backend | New read-only endpoints `/dashboard`, `/pipeline`, `/roles`, `/invoices`, `/reports`, `/reports/{type}`, `/reports/{type}/csv`, all needing only the existing read permission. No new permissions or tables. |
| Invoice due date | The invoice now falls due on the client's agreement payment terms (30 days when there is no agreement) instead of a fixed 30 days; a due date can still be chosen. |

Not done: reports are computed in memory per request, which suits agencies with up to a few thousand records; a very large agency would need the sums done in the database. The CSV endpoint exists but the screen builds its own CSV from the table already on screen.

Next free migration: V1065.

## Phase 4 (2026-12-02) – migration V1065

Closes the remaining known gaps.

| Area | Change |
|---|---|
| Ledger posting | Invoice, payment and credit-note postings that could not be built (missing account, no bank account) were only logged. They now go to Accounting's posting-problems queue, where they are seen and can be retried. |
| Payments to the ledger | The Record payment form never said which bank account received the money, so no payment reached the ledger. It now asks (chosen for you when there is only one linked account). |
| Refunds | When a paid invoice is credited the client has credit. "Record refund" pays it back: amount cannot exceed what is due, refunded money is tracked on the invoice, and the ledger gets receivables up, bank down. Table `reca_refunds`, `refunded_amount` on invoices. |
| Replacement search | On a placement that failed its guarantee, "Open replacement search" creates a new role for the same job, marked as the replacement (one per failed placement). A candidate placed on it carries no fee (fee source "REPLACEMENT"), has their own guarantee, and cannot be invoiced. Failed guarantees without a replacement show on the dashboard. |
| Signed agreement | Upload, replace and open the signed copy on each agreement (kept as evidence). |
| Candidate CV | The candidate uploads or replaces their own CV in the portal (PDF or Word, up to 10 MB), logged like an agency upload. |
| Erasure requests | The candidate can ask for their details to be erased. The agency sees the requests at the top of Candidates and either erases (name, contact details, skills, notes and CV removed; agreements withdrawn; portal login ended; placements and invoices stay as "Erased candidate") or refuses with a reason the candidate sees. Erasing is blocked while the candidate has open applications or placements in progress. |

Not done: refund payouts through the bank (this records a refund you paid; it does not send money); erasure does not search other modules or backups; password reset for the candidate portal belongs to the shared portal login.

Next free migration: V1066.

## Phase 5a (2026-12-02) – client profile, migration V1066

The client page now answers: who do we speak to, where are they, what do they do, what has passed between us, and how has it gone.

| Area | Change |
|---|---|
| Summary strip | Top of every client: where they are, what they do, who to speak to (main contact with phone and email links, preferred way to be contacted), new or established, client since, and which recruiter looks after them. |
| Contacts | Any number of people per client with their part in hiring (hiring manager, HR, finance, decision maker), one main contact, and who receives invoices. Table `reca_client_contacts`. |
| Activity | A log of calls, emails, meetings and notes, with who it was with, who logged it, and an optional follow-up date. Table `reca_client_interactions`. |
| Overview | Roles open and filled, fill rate, average days to fill, submissions, reach-interview rate, placements, guarantee failures, billed, collected, outstanding, average days to pay, why candidates were turned down, and plain-language signals (going well / keep an eye on / needs action). |
| Details | Address, city, province, postal code, website, what the business does, company size, preferred contact method, account owner. New columns on `reca_agency_clients`. |
| Backend | `GET /clients/{id}/profile` (one call for the whole page), `PUT /clients/{id}/details`, contact add/update/remove, interactions list and log. Read needs the read permission; changes need manage. |

How the figures are worked out: interview, offer and placement counts come from each submission's full stage history, not its current stage, so a candidate who was interviewed and then rejected still counts as interviewed. Fall-out and fit warnings only appear once there are enough placements or submissions to judge fairly (4 placements, 5 submissions). A client is "new" until it has a placement or is a few months old. A follow-up counts as due when the most recent log entry asked for one and its date has come.

Not done: no placements tab of its own (placements are reached through each role); the activity log is added to, not edited; the recruiter on a client is typed in, not picked from users.

Next free migration: V1067.

## Phase 5b (2026-12-02) – candidate profile, migration V1067

A recruiter no longer has to open the CV to know who someone is.

| Area | Change |
|---|---|
| Candidate page | Click any candidate in the pool. At the top: contact links, where they live, years of experience, highest qualification, when they can start, expected salary per month, right to work in South Africa, willingness to relocate. Below: summary, skills, notes, CV, where they have been put forward, consent, and an activity timeline. |
| CV | Opens on the same page when it is a PDF; Word files download. Opening is a deliberate click because every opening is written to the CV access trail. Upload and replace on the page. |
| Completeness | A bar shows how complete the profile is and names what is missing. |
| Warnings | Someone without the right to work here, or whose work permit has expired or expires within 90 days, gets a banner so it is settled before they are submitted. Information only: it does not stop saving or submitting. |
| Pool | Cards show location, experience, notice period and expected salary. Search also covers job title and town. |
| Not collected | ID number, date of birth, race, gender, marital status. They are not needed to match a candidate, and holding them without need goes against POPIA. Employers collect what they need themselves when they hire. |
| Backend | `GET` and `PUT /candidates/{id}/profile`. Viewing needs the candidate-read permission (as the pool does); saving needs manage. An erased candidate cannot be edited. New columns on `reca_candidates`; `CandidateResponse` carries the new at-a-glance fields. |

Not done: the candidate cannot yet edit these fields themselves in their portal; skills are still free text, so "Excel" and "MS Excel" are different skills; the profile does not yet show which roles would suit the person.

Next free migration: V1068.

## Phase 5c (2026-12-02) – role brief and South African advert checks, migration V1068

Opening a role now collects what a candidate or recruiter would otherwise have to ask, and checks the advert against the common South African rules.

| Area | Change |
|---|---|
| Role form | One form replaces the short pop-ups: type (permanent, contract with months, temporary), positions, start and closing dates, town, province, on-site/hybrid/remote, working hours, reports to, what the person will do, requirements, must-have and nice-to-have skills, years of experience, qualification, pay range per month/year/hour, probation, benefits, hiring contact (from the client's contacts), internal notes. New columns on `reca_requisitions`. |
| Completeness | A live panel scores how many of ten things candidates ask about are filled in and lists what is missing. |
| Wording check | Flags wording that may be unlawful: only affirmative-action candidates, naming a race, gender, age limits, marital status, pregnancy, religion, HIV, "able-bodied", and fees charged to candidates. Softer flags (age hints such as "young", gendered job titles, fitness wording, citizens only, native speakers, asking for ID numbers) are warnings. Each flag explains why. |
| Confirming | A role with flagged wording is not saved unless the person ticks that they have checked it; who confirmed and when is stored on the role. Cleaning the wording clears it. The older quick create and edit calls refuse flagged title or description outright. |
| Fair hiring section | Employment equity: tick that the client applies its plan, with suggested wording that encourages designated groups without shutting anyone out. Inherent requirements (what the job physically or otherwise needs, and why). Whether people who are not South African citizens are considered. Checks the client will run, with a note to tell candidates and get consent (POPIA). |
| Agency registration | Private employment agency registration number in Settings. Roles warn when it is missing and the advert text shows it. |
| Advert text | Built from the brief so it always matches: no client name, no pay, equity statement, registration number and "we never charge candidates a fee". Copy it into Candidates on the role to show it in the candidate portal. |
| Backend | `POST /requisitions/brief`, `GET` and `PUT /requisitions/{id}/brief`, `POST /requisitions/advert-check` (checks without saving), `GET /clients/{id}/contacts`. Manage permission to change or check; read to view. |

What the law behind this says, as found: the Employment Services Act requires private employment agencies to be registered and bars charging work seekers; the Employment Equity Act forbids unfair discrimination but allows lawful affirmative action and inherent job requirements, and an advert that says only affirmative-action candidates will be considered can be unfair discrimination; the Act also restricts medical and HIV testing. POPIA is applied as "collect no more than needed".

Not done, and worth saying plainly: this is a word-and-field checker, not legal advice. It will miss things (other languages, creative phrasing) and will sometimes flag harmless wording; that is why a person can confirm it. Whether a given equity preference is lawful for a given client depends on the client's own equity plan and sector, which this does not know. Have an employment lawyer review the rule list and the suggested wording before relying on it. Pay is optional on the form; some clients will not want it shown, and the advert text leaves it out either way.

## Phase 5d (2026-12-02) – candidate pool at scale, no migration

| What | How it works |
|---|---|
| Views | Tabs with counts: Available (default: active and not in a live process), In process (a live application or a submission at a client), Placed, Do not contact (only shown when someone is in it), Everyone. Erased candidates are never listed. |
| Sorting | Recently updated, newest added, name A–Z, most experience. The list of sorts is fixed on the server. |
| Paging | 24 at a time, with "Showing 1–24 of N" and Previous and Next. The server caps a page at 100. Search, view or sort changes go back to page 1. |
| Layout | Cards or a compact list, remembered per browser. The list is for scanning hundreds of people. |
| Pickers | Add-to-role and apply-to-role searches still look at everyone (view ALL). |
| Backend | `GET /candidates?view=&sort=&page=&size=` and `GET /candidates/counts`. |

Not done: no saved filters (town, skills, notice period) beyond free-text search, and no "best matches for this role" ranking.

## Phase 6a (2026-12-02) – candidate filters and tidy skills, no migration

| What | How it works |
|---|---|
| Filters | On the Candidates screen: skills (up to 3, all needed; whole skills, see Phase 7c), town, province, can start, right to work, at least N years, has a CV. They narrow every tab and the tab counts. |
| Skills | Still stored as a comma-separated list, but always tidied: trimmed, no repeats ignoring capitals, 40 characters and 40 skills at most. Shown as small tags on the cards. |
| Backend | `GET /candidates` and `GET /candidates/counts` take `city`, `province`, `notice`, `workAuth`, `minYears`, `hasCv`, `skills`. Values not on the lists are refused. |

Not done: no saved filter sets, and skills are not a fixed list, so "MS Excel" and "Excel" are different skills until matching learns synonyms.

## Phase 6b (2026-12-02) – best matches for a role, no migration

| What | How it works |
|---|---|
| Where | On a role, "Add a candidate" opens on **Best matches**; **Search the pool** is the other tab. |
| Who is compared | The 2000 most recently updated active candidates, leaving out anyone already on the role (applied, submitted or placed). Do-not-contact, placed and erased people are never suggested. |
| Score | Out of 100, counting only what the role asks about. Must-have skills 45, nice-to-have 10, years of experience 15, location 15 (same town full, same province 80%, willing to relocate 50%, remote counts as full), start date against notice period 10, pay against the role's maximum 5 (read per month). A role that says nothing to match on gets no list, and the screen says what to add. |
| Reasons and warnings | Every score comes with plain reasons ("Has 2 of 4 must-have skills (missing SQL, Power BI)"). Things to check sit beside the score, not inside it: needs a permit, permit expired or ending within 90 days, location or notice not recorded, expects more than the role pays. |
| Fairness | Nothing about who a person is is used: no age, gender, race, ID number or marital status exists in the data. |
| Backend | `GET /requisitions/{id}/matches?limit=` (default 20, never above 50). Candidate-read permission. Nothing is saved. |

Not done: skills match by name (one containing the other, 3 letters or more), so "Java" also matches "JavaScript" and "MS Excel" matches "Excel"; there are no synonyms or levels. Qualification is not scored because it is free text. The weights are a first guess and should be tuned with real placements.

## Phase 6c (2026-12-02) – Placements tab on the client page, no migration

| What | How it works |
|---|---|
| Where | A **Placements** tab on the client page, between Roles and Agreements. |
| What it shows | Everyone put forward to that client, newest first: candidate, role, stage, offered salary, fee, placed date, guarantee end date, and the invoice (number, status, amount still owed). A strip above counts put forward, still open, placed and still owed. |
| Still owed | Invoice total less credit notes less payments, never below zero. Placements with no invoice say "Not invoiced". |
| Erased candidates | Show as "Removed candidate". |
| Backend | `GET /clients/{clientId}/placements`. Same read permission as the rest of the client page. A client of another company is not found. |

## Phase 6d (2026-12-02) – interviews and a message log, migration V1069

| What | How it works |
|---|---|
| Book an interview | On a role, **Interviews → + Book interview**. Pick someone already being considered (or submitted) for the role, a date and time, length (15 minutes to 8 hours), phone, video or in person, the link, number or address, and who is interviewing. Round number defaults to 1. |
| Clashes | If the same person already has an interview that overlaps, the booking is still saved and a warning names the other role. Back-to-back is not a clash. |
| Move, done, no-show, cancel | Only a booked interview can be changed. Done, no-show and cancel take an optional note. Past times are refused (15 minutes of grace). |
| Candidate page | **Interviews** (all roles, with outcome notes) and **Messages and calls** (a short note of each call, email, WhatsApp or SMS, which way it went, optionally which role). Notes are added to, never edited. |
| Who can do it | Booking, moving, closing and logging need placement-manage; reading the candidate's interviews and messages needs candidate-read; the role's interviews need the normal agency read permission. |
| Not possible | Nobody who is erased or marked do-not-contact can be booked or logged against. |
| Erasure | When a candidate is erased, their message log is deleted and the notes and location on their interviews are cleared. The bookings stay so the role's history is whole. |
| Dashboard | A list of the next 7 days' booked interviews shows under "Needs your attention" when there are any. |
| Backend | `GET/POST /requisitions/{id}/interviews`, `PUT /interviews/{id}`, `POST /interviews/{id}/done|cancel|no-show`, `GET /interviews/upcoming?days=` (up to 90), `GET /candidates/{id}/interviews`, `GET/POST /candidates/{id}/messages`. |

Not done: no email or calendar invite is sent to the candidate and no reminder goes out. Messages are notes typed in, not copies of the real email or WhatsApp.

## Phase 6f (2026-12-02) – qualification and skill synonyms in matching, no migration

| What | How it works |
|---|---|
| Qualification | A role's minimum qualification is now scored (10 points, counted only when the role has one). The free text is read as a level: 1 matric, 2 certificate / N-level / trade test, 3 diploma or higher certificate, 4 degree or advanced diploma, 5 honours or postgraduate diploma, 6 master's, 7 doctorate. The highest level mentioned wins. Meets the minimum is full marks, one level below is half, further below is nothing. Only the level counts, never the field of study. |
| When it can't be read | A candidate with no qualification recorded, or one that can't be read ("Self taught"), is not marked down: the match shows a warning to check the CV. A role whose minimum can't be read ("Relevant tertiary") is not scored on it. |
| Skill synonyms | "MS Excel" and "Excel", "Power BI" and "PowerBI", "C#" and "c sharp", ".NET" and "dotnet" are the same once tidied. A short list of synonyms is also built in: JS/JavaScript, TS/TypeScript, Postgres/PostgreSQL, MSSQL/SQL Server, Sage Pastel/Pastel, Code 14/Code EC, PrDP/Professional Driving Permit, forklift licence/operator, and a few more. MSSQL is not treated as SQL. |
| Where it applies | Best matches for a role. The skill filter on the candidate pool still searches the words typed. |

Not done: "Java" still matches "JavaScript" because a skill containing another counts (an old rule, kept). The synonym list is in `RecAgencySkills` and is meant to grow with real use.

## Phase 6g (2026-12-02) – saved searches shared across the agency, migration V1070

| What | How it works |
|---|---|
| What changes | The saved searches from the candidate Filters panel are now kept on the server and shared with everyone in the agency, instead of in one browser. Any kept in the browser by the earlier version are moved up automatically the first time the page opens. |
| Saving | **Save these filters** asks for a name. Using a name that exists replaces that search, so a set can be kept up to date. Names are not case-sensitive, up to 60 characters; an empty filter set can't be saved; at most 50 per agency. |
| Using and deleting | **Saved searches** applies one; **Delete a saved search** removes it for everyone. Anyone who can manage placements can save or delete; anyone who can read candidates can use them. |
| What is saved | City, province, notice period, right to work, minimum years, has a CV, and up to 3 skills. Not the search words or the view tab. |
| Backend | `GET /saved-searches`, `PUT /saved-searches` (save or replace by name), `DELETE /saved-searches/{id}`. |

## Phase 6h (2026-12-02) – interview invites and reminders by email, migration V1071

| What | How it works |
|---|---|
| Invite | When booking, **Email the candidate an invite** (ticked by default) sends an email from the agency's name, replies going to the agency's email address, with a calendar file attached (.ics). The email gives the role, the date and time in South African time, how long, phone / video / in person with the number, link or address, and who they will speak with. It names the agency and the role but never the client. |
| Changes | **Move** with the tick sends the new time; the calendar file carries the same id and a higher sequence, so their calendar replaces the old entry instead of adding a second. **Cancel** with the tick sends a cancellation that removes it. A candidate who was never emailed is not told about a cancellation. |
| Email invite / Resend invite | On each booked interview, for a booking made without the tick or to send it again. Hidden when the candidate has no email address, or is erased or marked do-not-contact (those candidates are never emailed). |
| Reminder | An hourly sweep (7:00 to 20:00 South African time only) emails a reminder when a booked interview is within 24 hours, more than 2 hours away, the invite was sent more than 3 hours ago and no reminder has gone out. Only candidates who were invited get one. Moving the interview clears the reminder so the new time gets one. Only one instance runs the sweep at a time. |
| Log | Every email sent is added to the candidate's **Messages and calls** log ("Interview invitation emailed for Fleet Manager, Thursday, 3 December 2026 at 14:30"). |
| When it fails | The booking is saved either way. If there is no address or the mail server is down, the screen says so in plain words and nothing is marked as sent. |
| Backend | `POST /interviews/{id}/invite`; `sendInvite` on booking; `notifyCandidate` on move, cancel. Interview rows show `inviteSentAt`, `reminderSentAt` and `candidateHasEmail`. |

Not done: no reply tracking (replies go to the agency's own mailbox), no SMS or WhatsApp, and the candidate cannot confirm or decline from the email. The reminder window and hours are constants in `RecruitmentAgencyInterviewReminderScheduler`.

## Phase 6i (2026-12-03) – candidates keep their own details up to date, no migration

| What | How it works |
|---|---|
| In the candidate portal | **My details** now lets the candidate change: phone, current title and employer, highest qualification, years of experience, skills, a short "about you", town, province, willing to relocate, how soon they can start, expected pay per month, right to work (with the permit end date when it is a work permit) and a profile link. Everything is optional. |
| Not theirs to change | Name and email (the email is their login), the agency's notes, status and source. |
| Saving | Saves the whole form: a field left empty is cleared. The same checks as the agency's own form apply (notice period and right to work from the lists, permit date only with a permit, years 0 to 60, no negative pay), plus: province from the list, pay under R10 million a month, and the profile link must be a web address starting with https:// or http:// (so a pasted script cannot be shown to recruiters). An erased candidate cannot be changed. |
| What recruiters see | The new details feed straight into the pool filters and best matches. Nothing else changes on the agency side. |

## Phase 6j (2026-12-03) – read a candidate's CV and suggest their details, no migration

| What | How it works |
|---|---|
| On the candidate page | **Read CV for details** (next to Open CV) lists what could be picked out of the stored CV: name, email, phone, profile link, town and province, highest qualification, years of experience and skills. Each line has a tick box. Lines where the candidate already has a different value start unticked and say what is there now. |
| Nothing saves by itself | **Review and apply** opens the normal Candidate details form with the ticked values filled in. The recruiter checks and saves, or cancels. Ticked skills are added to the existing ones, not swapped in. |
| What it reads | PDF, Word (.docx) and older Word (.doc) files with real text, first 15 pages. Scans and photos (no text to read: that would need picture-reading software, which is not installed) and password-protected files give a plain message and the recruiter types the details instead. |
| How it works | Plain pattern rules inside the platform, no outside service, so a CV never leaves the system. Name from the top lines, email, South African phone formats, linkedin.com/in link (saved as https), town and province from the address block (a town alone gives its province), the highest qualification line, the largest "N years" on a line mentioning experience, and skills from the CV's own Skills section plus a list of well-known names (spelling variants and synonyms are not listed twice). |
| What it never reads | ID number, age, date of birth, race, gender or marital status. They are not suggested, so they cannot be saved by accident (POPIA). |
| Rights and trail | `GET /candidates/{id}/cv-suggestions` needs the same right as opening the CV (`RECRUITMENTAGENCY_CV`), because it does open it, and each reading is recorded in the CV access trail as an opening. |
| Job title and employer | Taken from the first dated entry under the experience heading: "Title, Employer, 2016 - 2024", "Employer | Title | Jan 2016 - Present", "Title at Employer (2019-2023)", or the title and employer on their own lines beside a dates line. Which part is the title is decided by job-title words (manager, accountant, driver…); when that cannot be told, neither is suggested rather than a wrong one. Added in Phase 7d, which also added .doc files (a new library, poi-scratchpad, in the pom). |
| Limits | Guesses. A CV with an unusual layout may give a wrong name or miss fields; that is why a person confirms. |

## Phase 7a (2026-12-03) – temp staffing: assignments, weekly timesheets, approval (migration V1072)

| What | How it works |
|---|---|
| New **Temps** section | In the Work group of the sidebar. Three parts: weeks waiting for approval, approved hours ready to bill (per client), and the list of temp assignments. |
| Assignment | A candidate placed with a client: role, start date, optional end date, **pay rate** (what the temp earns per hour) and **bill rate** (what the client pays per hour), overtime after N hours a week (default 45, the ordinary weekly limit under the BCEA) and an overtime multiplier for pay and for billing (default 1.5 each). Checks: bill rate must be above 0 and not below the pay rate; rates up to R10 000; multipliers 1 to 3. An erased or do-not-contact candidate cannot be placed. One live assignment per candidate at a time (back-to-back is fine). |
| Weekly timesheet | Monday to Sunday, hours per day in quarter hours (0 to 24). Hours on days before the start or after the end of the assignment are refused. Only weeks that have started can be captured. One timesheet per assignment per week. |
| Lifecycle | Draft, submitted, approved, or sent back with a reason (correcting a sent-back week makes it a draft again). Submitted and approved weeks are locked. A week with no hours cannot be submitted. |
| What a week is worth | Hours up to the threshold are regular, hours above it overtime. Pay = regular x pay rate + overtime x pay rate x pay multiplier; bill likewise. Rounded to the cent. Shown as an estimate while a draft; **frozen at approval**, so changing the rates later never rewrites an approved week. |
| Ready to bill | Approved weeks added up per client: weeks, hours, amount to bill (before VAT), amount owed to the temps and the difference. Invoicing from these is the next step (Phase 7b), so for now they are the figures to invoice by hand. Pay amounts are before PAYE, UIF and other deductions. |
| Rights | Reading: the usual read rights. Creating or changing assignments, capturing and submitting hours: `RECRUITMENTAGENCY_PLACEMENT_MANAGE`. **Approving or sending back: `RECRUITMENTAGENCY_BILLING_MANAGE`**, so the person who captures hours is not automatically the one who approves them. |
| Not covered yet | Invoices from approved hours, client sign-off of timesheets through the client portal, Sunday and public-holiday premiums as their own rule (use the multiplier or notes), minimum-wage check (the form reminds the recruiter), payroll export. |

## Phase 7b (2026-12-03) – invoice approved temp hours (migration V1073)

| What | How it works |
|---|---|
| **Invoice** button | On each client in "Approved and ready to bill" on the Temps screen. One click puts **every approved week not yet billed** for that client on one invoice. Pick the invoice date, an optional due date (otherwise the client's agreement terms, else 30 days) and whether to add VAT. The invoice starts as a draft and is sent from Billing like any other. |
| What the invoice says | One line: "Temp staffing, 23 Nov 2026 to 6 Dec 2026: Sipho Dlamini (40 h), Thandi Nkosi (32.5 h)", cut to 500 characters if there are very many temps. The amount is the sum of the weeks' billed amounts as frozen at approval. |
| Each week is billed once | Billed weeks are stamped with the invoice. The weeks are locked while the invoice is made, so two people invoicing the same client together cannot bill a week twice. Billed weeks drop out of "ready to bill". |
| Fits the rest of billing | A temp invoice is an ordinary agency invoice: payments, credit notes, refunds, the overdue list, the billing report and the revenue journal (to the same receivables, revenue and VAT accounts as placement fees; the journal lines read "Temp staffing") all work on it. It is not tied to a placement, so `placement_id` may now be empty; a database check keeps placement-fee invoices tied to their placement, and one invoice per placement still holds. |
| Credit notes | A credit note reduces what the client owes but **does not put the weeks back** to be invoiced again. If hours must be billed again, raise a new invoice by hand. |
| Rights | `RECRUITMENTAGENCY_BILLING_MANAGE`, the same as invoicing a placement. |
| Not covered yet | A printable timesheet schedule on the invoice, client approval of hours through the client portal, a payroll export of the pay amounts. |

## Phase 7c (2026-12-03) – the candidate pool's skill filter matches whole skills and synonyms (migration V1074)

| What | How it works |
|---|---|
| Before | The filter looked for the typed text anywhere in the skills, so "Java" also found "JavaScript", and "JS" did not find "JavaScript". |
| Now | Each candidate gets search keys worked out from their skills on every save: every skill as a whole and each word in it, with synonyms folded together (JS/JavaScript, Postgres/PostgreSQL, Customer Service/Customer Support, Code 14/Code EC and the rest of the built-in list). "Java" finds "Java" and "Java 17" but not "JavaScript"; "JS" finds "JavaScript"; "MSSQL" is still not "SQL". Capitals, spacing and "MS "/"Microsoft " prefixes do not matter. |
| Existing candidates | A start-up job fills in the keys for candidates saved before this, in batches of 500 (a few seconds for most agencies). Until it finishes, those candidates do not appear in a skill filter, though they still appear everywhere else. It runs again harmlessly at every start. |
| Saved searches and best matches | Unchanged: saved searches keep the skills as typed, and best matches already used the synonym rules. |
| Free-text search | The search box still finds any text in the skills, as before. |
| Limit | A skill typed in a different form that is not a synonym ("Bookkeeping" and "Book-keeping") is still two skills; add it to the built-in list when you meet it. |

## Phase 7e (2026-12-03) – Sunday and public-holiday premiums for temps (migration V1075)

| What | How it works |
|---|---|
| Premium multipliers | Each assignment now has a **Sunday** and a **public holiday** multiplier for pay and for billing (1 to 3). 1 means no premium, which is what every assignment made before this keeps. New assignments start at 1.5 for Sundays and 2 for public holidays; change them to what the contract with the temp and the client says. (The Basic Conditions of Employment Act sets 1.5 for Sundays and 2 for public holidays, with exceptions for people who ordinarily work those days, so this is left to the agency, not hard-wired.) |
| Public holiday calendar | Built in: the fixed South African holidays, Good Friday, Family Day, and the Monday after a holiday that falls on a Sunday. One-off holidays declared by the President (an election day) cannot be known in advance, so each day on the timesheet has a **holiday** tick the recruiter can use. |
| How a week is worked out | Hours on normal days: up to the weekly threshold are regular, the rest overtime (as before). Hours on a Sunday are paid and billed at the Sunday multiplier; on a public holiday at the holiday multiplier (a holiday on a Sunday counts as a holiday). **Sunday and holiday hours do not count towards the weekly overtime threshold**, because the premium already pays for them. Frozen at approval, with the Sunday and holiday hours, like the rest. |
| Screen | Day boxes show "PH" or "Sun" after saving; the week line shows overtime, Sunday and holiday hours and what the week is worth as last saved. The amounts always come from the server, so the estimate and the approved figure use the same rules. |
| Not covered | Night-shift allowances, standby pay, and "ordinarily works Sundays" exceptions (set the multiplier to 1.5 instead of 2 by hand). |

## Phase 7f (2026-12-03) – timesheet schedule for temp invoices and a payroll export (no migration)

| What | How it works |
|---|---|
| Timesheet schedule | Every temp invoice has a **Timesheet schedule (PDF)** on the Temps screen. It lists each temp's hours day by day for every week billed (regular, overtime, Sunday, public holiday), the rate and the line amount, with the invoice number and totals, so it can be sent with the invoice. |
| Temp invoices list | New card on the Temps screen: invoice, client, date, total, weeks billed, status. |
| Payroll export | **Payroll export** card: pick a date range (by the Monday each week starts) and download a CSV with one row per temp per approved week: hours by kind and gross pay before PAYE, UIF and other deductions. Excel-friendly (UTF-8 with BOM, CRLF). Cells that start with `=`, `+`, `-` or `@` are defused so a name cannot run as a formula. Limit: one year per export. |
| Permissions | Schedule and list: read access. Payroll export: the approve permission (it shows what people are paid). |
| Not covered | It is a report, not a payment. Exporting the same dates twice gives the same rows, so pay each week once. No bank file (ACB) and no tax calculation. |

## Phase 7g (2026-12-03) – clients confirm or dispute temp timesheets in the client portal (migration V1076)

| What | How it works |
|---|---|
| Client portal | A client with portal access sees a **Timesheets** tab (only when there are weeks waiting): each submitted week for its own temps, day by day, with **Confirm hours** or **Something is wrong** (a comment is required). The client can change its answer until the agency approves the week. |
| What the client sees | The temp's name, role, week, hours per day and the recruiter's note. Never pay rates, bill rates or amounts. |
| Agency screen | The "Waiting for approval" list has a **Client says** column: Confirmed, Disputed (with the comment, who and when) or Not answered. The week screen shows the same line. |
| Approval | The agency still approves every week; a confirmation is evidence, not a requirement. **A disputed week cannot be approved**: send it back, correct the hours and resubmit. Changing or resubmitting the hours clears the client's answer, so the client confirms what is actually billed. |
| Safety | The tenant comes from the client's grant; a week is only reachable if its assignment belongs to that client, anything else looks like it does not exist. The answer is recorded against the portal user's name. |
| Not covered | No email to the client when a week is submitted (they see it when they sign in), no reminder for unanswered weeks, and a confirmation is not required before approval. |

## Phase 6k (2026-12-03) – candidates confirm or decline interviews from a link; interview texts (migration V1077)

| What | How it works |
|---|---|
| Reply link | Interview invitations, new-time emails and reminders now carry a **Confirm or decline** button. It opens a page with no login (the secret in the link is the only credential) showing the candidate their own interview: role, time, how, who with. Never the client. Opening the page changes nothing (mail scanners open links); only the two buttons answer. The candidate can change their answer until the interview starts. |
| What the agency sees | On the interview: "Candidate confirmed" or "Candidate cannot make it" with their note, and "No answer yet". Each answer is also noted in the candidate's message log. **A decline emails the agency** (the Agency settings email) so nobody has to be watching; the interview itself is not changed, the recruiter decides whether to move or cancel it. |
| Moving an interview | Clears the answer, so the candidate confirms the new time. |
| Text messages | **Send text** on a booked interview sends the candidate a short SMS (agency, role, time, reply link) through the platform's SMS provider (BulkSMS when `sms.enabled=true`; with it off, the text is only written to the server log). It is only sent when someone presses the button, and is noted in the message log. Candidates who are erased or marked do-not-contact are never texted or emailed. |
| Reply tracking | The link is the reply tracking: answers come back into HandyFlow. Replies typed into the recruiter's own mailbox are not read; that would need access to the mailbox. |
| Needs | `app.frontend.url` must be set to the app's public address; without it emails and texts go out without the link. |
| Fix | Corrected a typing mistake in the calendar-file text escaping (`"\;"`) from Phase 6h that stopped the project compiling, and the test that expected it. |

## Phase 8a (2026-12-03) – assessments and checks on a candidate (migration V1078)

| What | How it works |
|---|---|
| Record | On the candidate's page, **Assessments and checks**: skills test, psychometric, reference check, qualification check, criminal record check, credit check, medical or other. Each has a name, who did it (the provider or the referee), the date, whether it is pending (booked) or completed, and, once completed, the result (pass, fail, inconclusive), an optional score out of a maximum (shown as a percentage), notes and the role it was for. |
| Result file | The report, certificate or signed reference can be attached (PDF, Word or picture, 10 MB at most). It is kept as Evidence against the assessment; a new file replaces the old one on the record. |
| History | Assessments are edited if they were wrong and never deleted; who recorded each one is kept. |
| Who can see it | Reading and opening files needs the candidate permission (these include background checks); recording and editing needs manage. |
| Erasure | When a candidate's details are erased, each assessment loses its notes, provider, score, result and file; the record of the date and kind stays so the role's history is whole. |
| Not covered | Booking the assessment with a provider, sending the candidate a test, and any automatic effect on the candidate's stage: a fail does not move or block anyone, the recruiter decides. |

## Phase 8b (2026-12-03) – structured interview results (migration V1079)

| What | How it works |
|---|---|
| Result | When an interview is marked **Done** (or afterwards, with **Record result** / **Edit result**) the recruiter records an overall rating from 1 to 5, whether they would put the candidate forward (strong yes, yes, maybe, no), and optionally a score from 1 to 5 for each thing looked at (technical skills, communication, culture fit, or their own, up to 12). The average of the scores is shown. |
| Where it shows | On the interview in the role and on the candidate's page, with who recorded it. The free-text note on the interview stays as before. |
| Rules | A result can only be recorded for an interview that was done, not a cancelled or no-show one. An invalid result stops the interview being marked done, so nothing is half saved. Replacing a result overwrites it. |
| Erasure | Erasing a candidate also clears the ratings and scores on their interviews. |
| Not covered | A fail or a "no" does not move or reject the candidate: the recruiter decides. Results are not yet used to rank candidates or in the client scorecard. |

## Phase 8c (2026-12-03) – client feedback on a candidate (migration V1080)

| What | How it works |
|---|---|
| In the client portal | On a requisition, each candidate put forward has **Give feedback**: proceed, hold or not for us, an optional rating of 1 to 5 and a comment. A "not for us" needs a reason. The client sees what it said last. The agency's email address gets a short email each time. |
| Recorded by the recruiter | On the candidate's page, **Client feedback** > **Record** for what was said on a call or in an email: which client placement, optionally which interview, who at the client said it, their view, rating and comment. |
| Rules | A client can only give feedback on its own candidates, and never on an erased candidate. Feedback is a history: it is added to, never edited or deleted. A failed email does not lose the feedback. |
| Reading | Seeing feedback needs the candidate permission; recording needs placement manage. |
| Erasure | Erasing a candidate clears the comments and ratings; the verdict and date stay. |
| Not covered | Feedback does not move, reject or place anyone: the recruiter decides. It does not yet feed the client scorecard or reports. |

## Phase 8d (2026-12-03) – one history for each candidate (no migration)

| What | How it works |
|---|---|
| History card | On the candidate's page, **History** lists everything in one place, latest first: added to the agency, applications (and rejections or withdrawals with the reason), being put forward and every stage change, interviews (booked, candidate's reply, result), assessments, calls, emails and texts logged, and client feedback. Filter by type; the latest 15 show with **Show more**. |
| Where it comes from | It reads the records the other cards already hold, so nothing is entered twice and it cannot disagree with them. |
| Who can see it | The candidate permission, because it shows messages, results and feedback. |
| Limits | The latest 300 events are returned; the card says when there are more. Assessments appear on their date (start of day, South African time). After erasure the history keeps its dates and kinds but the messages, comments and ratings are already gone. |
| Not covered | Changes to the candidate's own details (name, phone, skills) are not logged as events because they are not recorded anywhere to read from. |

## Documentation set (2026-12-03) – no code, no migration

Twelve documents under `docs/recruitmentagency/` with an index (`README.md`): overview and architecture, functional reference, data dictionary and API reference (both generated from the code by `tools/generate_reference_docs.py`), security and permissions, compliance (POPIA and labour law, with the items that need legal review marked), user guide, portals guide, administration and operations, testing and a 38-step acceptance script, known gaps and roadmap, and design decisions with a glossary.

## Fix (2026-12-03) – first start-up against PostgreSQL (no migration)

The first real start-up (dev profile, PostgreSQL 16) compiled all sources and applied V1069 to V1080, then stopped at Hibernate schema validation: `reca_client_feedback.rating` and `reca_interviews.result_rating` are `SMALLINT` in the migrations while the entities declared `Integer`. Both fields now carry `@JdbcTypeCode(SqlTypes.SMALLINT)`; the applied migrations are unchanged. The generated data dictionary was also missing columns added with several `ADD COLUMN` clauses or `NUMERIC(x,y)` types; the generator is fixed (463 columns now) and every entity field type was checked against it: no other mismatch.

Next free migration: V1081.

