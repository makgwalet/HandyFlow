# Clinic changelog

Newest first. The plan this follows is `10-CLINIC-MODULE-PLAN` (P0 list). Clinic stays parked for new features until the owner unparks it; these are fixes.

## 1022 — Credit notes need a second person

**What changed** (owner decision, 26 Dec 2026: always; the Practice Manager and Clinic Administrator approve)
- Asking for a credit note (`POST /billing/credit-notes`, right `CLINIC_CREDIT_NOTE_ISSUE`) now writes a **request** and nothing else. The account, the statement, the outstanding list and the PDF do not change until a different person approves.
- New right `CLINIC_CREDIT_NOTE_APPROVE` (money control; never granted by any coarse right). Migration V1511 grants it to every role that already holds `CLINIC_REPORT_READ`, and the Practice Manager and Clinic Administrator templates carry it.
- `POST /billing/credit-note-requests/{id}/approve`: a different person; the amount is checked again against what is left on the visit; the credit note is then issued exactly as before (numbered `PCN-`, never edited), with the asker recorded as `issued_by` and the approver as `approved_by`.
- `POST .../{id}/reject` (a different person, with a reason of at least 10 characters) and `POST .../{id}/withdraw` (only the person who asked). `GET /billing/credit-note-requests` lists requests (one patient or the waiting ones of the practice).
- What is already waiting counts against what can be asked for on a visit, so two requests cannot add up to more than is left.
- The database refuses a decision by the person who asked, an approval without a credit note, a short turn-down note, any change to what was asked for, any change after a decision, and any delete.
- Audit: `CLINIC_CREDIT_NOTE_REQUESTED`, `_APPROVED`, `_REJECTED`, `_WITHDRAWN`, plus the existing `CLINIC_PATIENT_CREDIT_NOTE` (now recorded under the approver). No reason text goes in the audit entries or the log.
- Screen: "Ask for a credit note" on the patient account, a **Credit note requests** list (Approve, Turn down, Take back), and the waiting requests of every patient at the top of Billing for people who can approve.

**What this does not do**
- Credit notes issued before this patch are untouched (their `approved_by` is empty).
- The reason, and the note for a turn-down, stay internal and are never printed.
- Nothing is posted to the books; the accountant still records credit notes.
- Existing practices: roles that already hold `CLINIC_REPORT_READ` receive the approve right. A practice that wants a different set of approvers changes it under roles.
- Someone who holds both rights can still never approve their own request.

## 1009 — Credit notes: screen and PDF

**What changed**
- Account screen: a **Credit note** button on each visit that can be credited (for people with `CLINIC_CREDIT_NOTE_ISSUE`), a window with amount and reason (the screen refuses an amount over what is left on the visit, a short reason, or more than two decimals), and a **Credit notes** list (for people who can read payments) with each note's number, date, reason, amount, a PDF button and the total credited. The account and list refresh after a note is issued.
- `GET /billing/patients/{patientId}/credit-notes/{id}/pdf` (needs `CLINIC_PAYMENT_READ`): a one-page PDF with the practice name, `PCN-` number, date, patient, visit date and amount. It lives under the patient so the read is written to the access log against that patient, and a note of another patient is "not found".
- The reason is internal and is **not printed**. The PDF has no tax, VAT or legal wording.

**What this does not do**
- Still nothing posted to the books, and no second approver (see 1008).
- The PDF is not emailed to the patient from here.

**Checks run:** server wiring tests (10) and 5 of 5 breakages caught; web `accountView` and Account tab tests, 19 of 19 breakages caught. **Not run:** Maven/Spring, the PDF actually rendering, a real browser.

## 1008 — Patient credit notes (server, V1503)

**What changed**
- A credit note reduces what a patient owes on one visit (the visit's patient portion). `POST /billing/credit-notes` (visit, amount, reason of at least 10 characters) needs the new right `CLINIC_CREDIT_NOTE_ISSUE`; `GET /billing/patients/{id}/credit-notes` lists them (needs `CLINIC_PAYMENT_READ`).
- A credit note can never take a visit below nothing (the most you can credit is the visit's patient portion less earlier credit notes), never touches what the scheme owes, and is refused on a draft, rejected or voided visit. Notes are numbered per practice, `PCN-000001` onward, so they are never mistaken for the scheme-side credit notes (`CN000001`).
- Stored in `clinic_credit_notes`, append-only (edits and deletes are refused by the table). Issuing locks the patient so two people cannot credit the same visit past what is left, and writes an audit event (the reason is not copied into it).
- Effect on figures: the patient's Account (each visit's patient portion), the Outstanding list, the oldest-visit-first payment linking and the statement totals all take credit notes off what was billed. The statement shows a "Less credit notes" line (amount only; no number or reason is printed) for notes issued in the statement's period.
- V1503 grants the new right to every role that already holds `CLINIC_PAYMENT_REVERSE` (the Clinic Administrator tier) and raises those practices' token version once. The Clinic Administrator template holds it; the Practice Manager does not. Safe to run twice.

**What this does not do**
- **Nothing is posted to the books.** The practice's accountant records the matching entry (reduce Accounts Receivable and the income that was billed). Until then the ledger and the patient account will differ by the credit notes. Which accounts to use is an owner decision.
- If the patient had already paid more than is now owed, the extra is not turned into money on account automatically; it shows as paid over the balance and can be handed back with a refund.
- No printable credit note yet and no screen: the numbered PDF and the screen are the next patch.
- No second-person approval: one person with the right issues it, with a reason, and it is audited. You skipped this question; say if you want a second person, or one above an amount you choose.
- No tax or legal wording anywhere.

**Checks run:** `CreditNoteRulesTest` (9); 27 of 27 deliberate breakages caught; V1503 run twice on scratch Postgres (right granted to the holder role only, token bumped once, updates and deletes refused, duplicate number, zero amount and a short reason refused). **Not run:** Maven/Spring, a real request, the PDF.

## 1006 — Account screen: which refunds count (server list field plus web)

**What changed**
- The refund list for a patient (`GET /billing/patients/{id}/refunds`) now says, per refund, how much of it was taken off what the patient paid (`counted`): the full amount for a refund made since 1005, nothing for an older one.
- The Account screen's "Handed back to the patient" section now says so in plain words (all taken off, some taken off, or shown for the record only) and marks each row "Taken off paid" or "Record only". The old sentence "It does not change the figures above" now appears only when no listed refund counts, which fixes the wording left over from 1001.

**What this does not do**
- No change to any figure; those moved in 1005.
- Not opened in a real browser; not built with Maven (the new field is read in one SQL statement and one constructor).

## 1005 — Money handed back counts against what was paid (server, migration V1501)

**What changed (owner decision, 25 Dec 2026)**
- When money is handed back to a patient (1000), the balance now goes back up by the part that had been paying visits. Money handed back from a payment is taken **first from what was on account** (it was not paying any visit, so no balance moves), **then from the newest visit** the payment had been linked to, then the next newest, never more than that visit holds. Example: a R200 payment linked R100 to an older visit, R80 to a newer one, R20 left on account; handing back R130 takes R20 from the account, R80 from the newer visit and R30 from the older, and those two visits owe R80 and R30 again.
- New table `clinic_patient_refund_parts` (V1501, append-only, one row per part of a refund; an empty visit means money that was on account). It is written in the same step as the refund. Linking a payment to visits now knows about money already handed back from account, so that money is not linked again.
- **Account screen:** "paid by patient", each visit's paid figure, and the balance owing follow. **Outstanding list:** total paid is after money handed back. **Statement PDF:** a new line "Less money handed back" between "Total paid" and "Balance owing" (money handed back in the statement's period, by South African date); the HANDED BACK TO YOU note says how much of the list was taken off.
- Reports: unchanged. Takings already shows money handed back as its own column and the debtors report is about scheme money.

**What this does not do**
- Refunds recorded **before** this patch have no parts and are **not** counted: they stay on the account as information, as in 1000 to 1002. Nothing is back-filled, so nothing changes on the day V1501 runs. Their statement lines carry the note "handed back earlier and shown for information".
- The Account screen still says refunds "do not change the figures above"; that wording and a "taken off" display are in the web patch that follows (1006). Until then the figures are right but that sentence is wrong.
- No change to the ledger entries (still Dr Accounts Receivable, Cr bank), and no credit notes for patients.

**How it was checked**
- `RefundSplitRulesTest` (16 tests), `StatementRefundRulesTest` (14), `AccountRulesTest` (10) pass here; 27 mutations all caught. V1501 ran twice on a scratch Postgres with the real clinic tables; the example above was seeded and the owed, net-per-visit and counted queries returned the figures in it; updates, deletes and a zero amount are refused. The isolation test passes.
- **Not run:** Maven, Spring wiring, a real refund through the endpoint, the statement PDF itself. Please build, then: take a payment spread over two visits, hand part back, and check the account, the Outstanding list and the statement agree.

## 1004 — Reports screen (web only, no server change)

**What changed**
- New **Reports** section in the Clinic menu (under Money), shown only to people who hold `CLINIC_REPORT_READ` (1003): the Practice Manager and Clinic Administrator. Nobody is shown it because of an older billing right.
- Pick one of the four reports; for takings, claim outcomes and activity choose the first and last day (it starts as the first of this month to today). Debtors by scheme has no dates and says it is always as at today.
- The table shows money as rand with two decimals, counts as whole numbers, a bold Total row, and the server's notes underneath. An empty period says nothing was recorded. A period the server would refuse (a missing day, first after last, more than 366 days) is explained on screen and nothing is sent. A server refusal shows its message.
- **Download CSV** fetches the same report as a file for the chosen period.

**What this does not do**
- No charts, no printing and no saved or scheduled reports.
- Not opened in a real browser here; the screen is tested with a mocked server.

## 1003 — Practice reports: takings, claim outcomes, activity, debtors by scheme (server, migration V1500)

**What changed**
- New reports under `GET /api/v1/clinic/reports/{key}?from=&to=` (JSON table) and `.../{key}/csv` (the same table as a file), for `takings`, `claim-outcomes`, `activity` and `debtors`. `GET /api/v1/clinic/reports` lists them. The screen that shows them follows in 1004.
- **Takings:** per day, patient payments by cash, card and EFT, scheme payments received, payments reversed, and money handed back to patients (1000), with a total row.
- **Claim outcomes:** claims submitted in the period, per scheme, and where each stands today (awaiting, accepted, part paid, paid, rejected, voided), with the scheme portion.
- **Practice activity:** per practitioner, appointments booked, completed, cancelled and missed (no-show or not seen), and visits signed in the period. The note under the table gives the number of new patients registered in the period.
- **Debtors by scheme:** open claims (submitted, accepted, part paid) per scheme, with scheme portion, paid (net of reversed scheme payments), written off, credited, still owed, and the days since the oldest open claim was submitted. It is always as at today (South African date); the period is ignored.
- The reports hold **totals only**: no patient name, number, contact detail, diagnosis, note or claim reference is read by any report query (a test scans for this). Reading only; nothing is changed or posted.
- A period is at most 366 days. The CSV has a header row, two-decimal amounts with a dot, CRLF line ends and a byte-order mark so Excel opens it correctly. Text that starts with `=`, `+`, `-`, `@`, tab or return gets a leading apostrophe so a spreadsheet will not run it as a formula.
- New right **`CLINIC_REPORT_READ`** (V1500; sensitivity FINANCIAL, read only). It is in the **Practice Manager** and **Clinic Administrator** templates only. It is not tied to any old coarse right, so people who can already see billing do not get it. For existing practices V1500 gives it to roles that already hold `CLINIC_PAYMENT_REVERSE` (the Clinic Administrator tier) and raises that practice's token version once; practice managers' existing roles need the right added by the practice. Running V1500 twice changes nothing the second time.
- The access log skips the report reads (they show practice totals, not a patient record); the isolation test lists them with that reason.

**What this does not do**
- No screen yet (1004). No report of clinical content, and nothing framed as a compliance or conformity report.
- Day boundaries use the dates as stored. Payment and appointment times are stored without a time zone and are read as South African dates, as elsewhere in Clinic.
- "Missed" counts `NO_SHOW` and `NOT_SEEN`. Appointments without a practitioner appear on a "No practitioner" row.
- The statement of what a scheme owes is the practice's own records; it is not a reconciliation with the scheme.
- The E6 manifest files under `docs/iam/` are generated proposals and were not regenerated; add `CLINIC_REPORT_READ` when they are next produced.

**How it was checked**
- Rules (period, total row, CSV, file name) and source-scan tests: `ClinicReportRulesTest` (28 tests) pass here; 31 mutations all caught. The four queries were run on a scratch Postgres with the real clinic tables and seeded rows (another practice's rows left out as expected). V1500 was run twice on a scratch copy of the permission tables.
- **Not run:** Maven, Spring wiring, Hibernate, the real security chain, a request to the endpoints. Please build, then open each report as a Practice Manager and as a Clinic Administrator, and once as someone without the right (expect 403).

## 1002 — Patient statement lists money handed back (server only, no migration)

**What changed**
- The patient statement PDF (download, and the emailed copy, which is the same file) now has a **HANDED BACK TO YOU** section after the payments: each refund made in the statement's period, by South African date, with its amount, and a total. The section is left out when nothing was handed back in the period.
- It is shown for information only. "Total paid" and "Balance owing" on the statement are **not** changed by refunds (the owner's decision in 1001), and the section says so.
- The reason a refund was given is internal and is never printed on the statement.

**What this does not do**
- Balances, the Outstanding list and the account screen's figures are unchanged.
- The PDF itself was not rendered here (the PDF library is not available to me); the period rules are tested on their own and the layout code is checked from source text. Please open one statement with a refund in it after you build.

## 1001 — Patient refunds: the screen, and a "Handed back" list on the account (server and web, no migration)

**What changed**
- Patient file > Account: each payment has a **Hand back** button for people who hold `CLINIC_PAYMENT_REVERSE` (the Clinic Administrator). It opens a box for the amount (never more than is left on that payment), the bank account the money left, and a reason (10 to 500 characters), and says plainly that nothing is paid out from here and a refund cannot be changed afterwards. A server refusal shows in the box and keeps it open. The button disappears once a payment is fully handed back.
- Below the payments, a **Handed back to the patient** list (for people who may read payments) shows each refund with its date and reason, and the total. It says it is shown for the record and does not change the figures above: **balances, visit paid figures and statements are unchanged** (decided with the owner).
- New server call `GET /api/v1/clinic/billing/refund-banks` (`CLINIC_PAYMENT_REVERSE`): the same bank list scheme payments use (active and linked to a ledger account), so a person who can refund does not also need the allocation right.

**What this does not do**
- Nothing here pays money out. The refund list and the bank list are the only new reads.
- The patient's statement PDF and the Outstanding list do not show refunds yet.
- Credit notes on the patient side are not built.
- Only the Spring wiring is new and was not compiled or run here; the screen was not seen in a browser.

## 1000 — Patient refunds: record money handed back (server only, migration V1499)

**What changed**
- A Clinic Administrator (the right `CLINIC_PAYMENT_REVERSE`, the same one that reverses a scheme payment) can record money handed back to a patient against one of that patient's own payments: `POST /api/v1/clinic/billing/payments/{paymentId}/refund` with the amount, the bank account the money left, and a reason of 10 to 500 characters. `GET /api/v1/clinic/billing/patients/{patientId}/refunds` lists a patient's refunds (`CLINIC_PAYMENT_READ`; it is access-logged as a read of the patient file).
- The amount must be more than zero, in cents, and no more than what was paid on that payment less earlier refunds. The payment row is locked while this is checked, so two people cannot hand back the same money twice.
- New table `clinic_patient_refunds` (V1499): append-only (a database trigger refuses edits and deletes), amount above zero, a reason, who and when. No card or account numbers are held.
- The refund is recorded first and the books follow in a second step: Dr Accounts Receivable (1100), Cr the ledger account of the bank account chosen. If that posting fails (for example the chart of accounts has no 1100) the refund still stands and the failure shows in Accounting's posting problems under the key `clinic:patient-refund:<id>` (same queue as 0997). The posting memo names the payment, not the patient.
- Audited as `CLINIC_PATIENT_REFUND`.

**What this does not do (decided with the owner)**
- Nothing here pays money out. The practice hands the money back itself (cash, EFT or card machine) and records it here.
- The payment and its links to visits are not changed: a visit that was paid still shows as paid, and the patient's balances and statements do not yet show the refund. That, the screen, and credit notes on the patient side are the next patches.
- A refund cannot be undone or edited. A mistake is answered with a note and a correcting entry in the books.
- Only the Spring wiring is new and was not compiled or run here. The table was run twice on a scratch Postgres 16 (amount zero, short reason, update and delete all refused).

## 0998 — Filling in a letter template for a patient or visit is now access-logged (server only, no migration)

**What changed**
- Opening a letter template filled in for a patient (`patientId`) or a visit (`consultationId`) is now recorded in the access log as a read of that patient file or consultation. If both are given, both are recorded. This closes the gap named in 0996.
- A template opened with neither id holds no patient data and is not logged.
- The access log stores the path only. The query (names, ids, recipient) is used to find whose record was opened and is never stored.

**What this does not do**
- Still not logged, because they hold no patient data: letterhead logos, question groups, visit-type groups and stages, practitioner time-off and working hours.
- Only the Spring wiring is new and was not compiled or run here. `ClinicAccessLogRenderTest` runs the id-finding on its own (7 tests); the wiring is checked from source text by `ClinicIsolationRulesTest`.

## 0997 — A failed clinic money posting shows in Accounting's posting problems (server only, no migration)

**What changed**
- A write-off or scheme payment that cannot reach the ledger is now also listed in Accounting > posting problems, not only on the clinic's own "money waiting" list. Two cases:
  - a missing account (for example Accounts Receivable or Bad Debts is not in the chart of accounts) is queued with a plain reason before the error is raised;
  - a posting that fails for any other reason (the journal build or save) is queued with its journal, so Accounting can retry it there. When it later posts, the problem closes itself.
- A scheme payment that is still waiting for someone to choose a bank account is **not** queued: it is waiting, not failing. It stays on the clinic's waiting list.
- The queue line reads "Clinic: Claim write-off on claim <id>" (or scheme payment). No patient name or reference is put there.
- One key per clinic posting record (`clinic:money-posting:<id>`), the same one the journal already used, so a retry cannot post twice.
- The clinic's own FAILED status and "money waiting" screen are unchanged.

**What this does not do**
- A retry from Accounting's queue posts the journal but does not mark the clinic's own row as posted. The clinic row catches up the next time "Post waiting" is run, which finds the existing journal and does not post again.
- Only the Spring wiring is new; it was not compiled or run here. The new test `ClinicMoneyQueueRulesTest` checks the rules and the wiring in the source text.

## 0996 — Tenant-isolation and access-log tests; reads of appointments, prescriptions and claims are now logged (server, small web label change, no migration)

**What changed**
- The access log now also records a successful read of one appointment (`/appointments/{id}...`), one prescription (`/prescriptions/{id}...`) or one medical-aid claim (`/billing/claims/{id}...`, including its PDFs and ledger). They show in Clinic > Access log as "Appointment", "Prescription" and "Medical-aid claim". A read under a patient path is still recorded as the patient.
- New test `ClinicIsolationRulesTest` reads the Clinic source and fails the build when:
  1. a repository `@Query` does not filter on the practice (short allow-list with a reason for each: shared catalogues and the scheduler sweeps);
  2. a repository is called by id or for "all" without the practice, outside a short list of reviewed places;
  3. hand-written SQL on a `clinic_` table has no practice filter beyond the reviewed counts per file (shared question library and growth references are shared by design);
  4. a Clinic endpoint has no permission check (the only public one is the document verification check);
  5. a read of one record by id is neither access-logged nor on the explained list;
  6. the log is not wired to every Clinic GET, or skips more than the access-log screen itself.
- `ClinicAccessLogServiceTest` covers the three new record types.

**What this does not do**
- The tests read source text. They do not run a request through Spring or the database, and they cannot see a filter that is present in the text but bypassed by logic (for example `1=1 OR`). Mutation checks confirmed this limit.
- Only reads of one record are logged. List and search screens are not.
- **Known gap, not fixed:** rendering a letter template with a patient or consultation id in the query is not logged, and can fill patient fields. It is on the explained list in the test, so it shows up in review. Also not logged: question groups, visit-type groups and stages, practitioner time-off and working hours, and the letterhead logo (no patient data).
- No cross-practice leak was found in the review. The review is not a security assessment.

## 0995 — AI switch screen, and the lab AI button follows it (web only, no migration)

A new "AI help" entry under Practice setup (CLINIC_ADMIN only). It says in plain words what is sent to the outside provider (the lab name, the time the sample was taken and the result values) and what never is (the patient's name, ID number or contact details, or the uploaded file's name). It shows Switched off or Switched on. To switch on, an administrator ticks that they understand and that their patient consent and provider agreement are in place, then presses Switch on; Switch off is one click. A refusal from the server is shown. On a patient's lab results, the AI button is hidden while the practice has AI off (and while the setting is loading or the user may not see it), and the box says it is switched off and where to turn it on. The screen no longer sends the patient's name to the server at all.
- New: `AiSettingsTab.tsx`, `labAi.ts`; changed `LabsTab.tsx`, `ClinicPage.tsx`, the Clinic menu.
- Checks: 10 new tests in `AiSettingsTab.test.tsx`; 24 mutations all caught (3 missed at first: one test added for saving-in-progress, one for the wording, one equivalent mutant removed); Clinic and navigation suites 128 files, 836 tests; tsc 38 (same as before). Not run: a real browser. The tick-box wording is mine; no legal claim is made.

## 0994 — AI help with lab results is off unless the practice switches it on (server only, migration V1498)

Closes CLN-03. Before this, the "interpret with AI" button on a lab result sent the patient's name (typed into the request) and the result values to an outside AI provider whenever a provider key was set on the server.
- New table `clinic_ai_settings` (one row per practice, `lab_ai_enabled`, off when there is no row). Existing practices are therefore **off** after this patch.
- `GET /api/v1/clinic/ai-settings` (CLINIC_ADMIN or CLINIC_RESULT_INTERPRET) and `PUT /api/v1/clinic/ai-settings` (CLINIC_ADMIN only). Each change is audited (`CLINIC_LAB_AI_ENABLED` / `CLINIC_LAB_AI_DISABLED`).
- `POST /lab/results/{id}/interpret-ai` now refuses with a clear message while the switch is off, before it reads the result or contacts the provider. When it is on, each interpretation saved is audited (`CLINIC_LAB_AI_INTERPRETED`, the result id only).
- What is sent is built in one place (`ClinicAiRules.labPrompt`): the lab source, the collection time and the result values. Never the patient's name, ID or contact details, and never the uploaded file's name (it can carry a name). The `patientFullName` request parameter is still accepted by the endpoint so the current screen does not break, but it is ignored.
- Screens for this are in 0995. Consent from the patient, and a processor agreement with the provider, are for the practice to settle; this switch does not make that decision for them. This patch makes no legal or POPIA conformity claim.
- Checks: `ClinicAiRulesTest` 5 pass; 27 mutations all caught (one missed at first, fixed); V1498 run twice on a scratch Postgres, with the upsert and the default tried. Not run: Maven, and the service and controller against Spring (checked by reading and source tests only).
