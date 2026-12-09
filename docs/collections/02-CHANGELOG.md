# Collections changelog

## 0529 — Collections Agency: trust controls, first slice

**What changed (Collections Agency only; Debt Collection untouched)**
- A debtor payment is refused (409 `DUPLICATE_RECEIPT_REFERENCE`) when the same reference was already recorded for that client. Blank references are still allowed. Comparison ignores case.
- New `POST /api/v1/collections-agency/trust-transactions/{id}/reverse` (ADMIN, reason required). It adds a `REVERSAL` row pointing at the receipt, puts the amount back on the debtor's balance (never above the original debt; a RECOVERED account reopens as IN_PROGRESS) and lowers the client's trust balance. Refused with 409 `RECEIPT_NOT_REVERSIBLE` if already reversed, not a receipt, or the money has already been remitted. The receipt row is never edited.
- New `GET /api/v1/collections-agency/clients/{id}/trust-reconciliation`: receipts, reversals, remittances, expected balance (receipts − reversals − remittances), the balance recorded on the client, the difference and whether they match.
- Fixed the commission invoice and remittance notes, which printed a literal `%%` (now `%`).
- Migration V1184: `reverses_transaction_id`, `REVERSAL` type, a check that a reversal always names its receipt, and a unique index so a receipt can be reversed once. Safe to re-run.

**Known limits**
- An overpayment still clamps the debtor balance to zero, so reversing it cannot restore more than the original debt. Separate overpayment tracking is not built yet.
- No screens yet: these are API only. The existing agency page has no tests or trust screens.
- Two-person remittance, recorded bank payment reference, commission expenses and the VAT decision are not built (VAT and self-approval still need your decisions).
- No audit-trail entry beyond the ledger row itself (the Agency module does not use the audit facade today).

**Checked**
- `CollAgencyTrustRulesTest` (4 tests: duplicate reference, reversal rules, reconciliation sums) compiled and passed in my workspace.
- V1184 applied twice to a scratch PostgreSQL 16 on the Agency tables: re-run is clean, a second reversal of the same receipt and a reversal with no target are both rejected by the database.
- Parse-level and project-source argument check of all changed Java files: clean.

**Not run**
- Maven compile and Spring start (Maven Central is blocked from my workspace), so the service, controller and repository query changes are unproven until you build.
- `CollAgencyReversalModelTest` (needs JPA/Lombok to compile; written, not run).
- The new endpoints against a running app.

## 0530 — Collections Agency: optional two-person remittance

**What changed (Collections Agency only; off by default, so nothing changes until you switch it on)**
- New settings `GET/PUT /api/v1/collections-agency/trust-settings` (PUT needs ADMIN): `requireRemittanceApproval` and `allowSelfApproval`, both false by default.
- With approval required: `POST /clients/{id}/remittance-requests` records a request with the amount held at that moment (one open request per client). `POST /remittance-requests/{id}/approve` (ADMIN) needs the bank payment reference, must be a different person from the requester, and is refused if the amount held has changed since the request. It then runs the existing remittance and stores the payment reference in the ledger note. `POST /remittance-requests/{id}/reject` closes it. `GET /clients/{id}/remittance-requests` lists them.
- A sole user can approve their own request only when `allowSelfApproval` is on, and a reason is then required and recorded on the request.
- With the setting on, the old direct `POST /clients/{id}/trust-transactions/remittance` returns 409 `REMITTANCE_APPROVAL_REQUIRED`. With it off it works as before (the bank reference is optional there).
- Migration V1185 adds `collagency_trust_settings` and `collagency_remittance_requests` (re-runnable; a unique index allows one pending request per client).

**Known limits**
- API only, no screens. No notification to the approver. Requests cannot be cancelled by the requester yet (only rejected by an admin).
- VAT on commission and commission expenses still undecided/unbuilt.

**Checked**
- `CollAgencyRemittanceRulesTest` (5 tests) compiled and passed.
- V1185 applied twice to scratch PostgreSQL 16 after V1184: clean. Settings upsert twice works; a second pending request for the same client is rejected; a new one is accepted after the first is rejected.
- Parse-level check of the new and changed files shows no new errors (two existing errors in untouched Agency files come from libraries missing in my workspace).

**Not run**
- Maven compile and Spring start. The service uses `JdbcTemplate` directly; its SQL strings were run by hand, not through the service.
- The controller test with the new mock (`CollAgencyTrustControllerTest` gained a `@MockitoBean` for the approval service) and the endpoints against a running app.

## 0531 — Debt Collection: My Work screen

**What changed (front end only; no back-end change)**
- New section **My Work** in Debt Collection (above Cases): counts per priority band, then the collector's ranked items from the existing `/api/v1/debtcollection/work-items/my`. Each row shows type, debtor, case number, balance, due or overdue wording, priority band and score, and the plain-words reasons behind its ranking.
- **Complete** offers only the outcomes valid for that item's type (from the server's `allowedDispositions`); "Other" and "No action required" need a note. **Snooze** needs a future date and a reason. Both buttons show only with manage permission, and the server's message is shown if a save fails.

**Known limits**
- Not yet: team queue and reassignment for supervisors, priority override, manual item creation, history view, a link from an item to its case, paging beyond the first 25 items.

**Checked**
- 9 new tests (3 logic, 6 screen) pass; the whole Debt Collection folder passes (45 tests); `tsc` reports nothing for these files.

**Not run**
- The screen in a browser against the running back end.

## 0532 — Debt Collection: promise-to-pay panel on a case

**What changed (front end only; no back-end change)**
- A **Promises to pay** panel in the case detail (above Disputes), using the existing promise-to-pay API. It lists each promise with amount, date, status, grace end, amount received and shortfall, terms and who recorded it.
- **+ Record promise** (amount, date, how it was promised, one-off or recurring with further promises, grace days, terms, and whether the debtor confirmed). The date cannot be in the past; grace days 0–30 and further promises 0–60 match the server's limits.
- Per promise, with manage permission: **Debtor confirmed** (proposed only), **Record payment** (for money Invoicing does not show yet), **Re-check payment**, **Cancel promise** (reason required). The server's message is shown if a save fails.

**Known limits**
- Not yet: the promise history/events view, the receipts list, the performance metrics, and linking a promise to the work item that prompted it.

**Checked**
- 9 new tests (3 logic, 6 panel) pass; whole Debt Collection folder passes (54 tests); `tsc` reports nothing for these files.

**Not run**
- The panel in a browser against the running back end.

## 0533 — Debt Collection: communications timeline and send on a case

**What changed (front end only; no back-end change)**
- A **Communications** panel in the case detail (above Promises to pay): the unified timeline, newest first (messages, contact log and promise events from `/cases/{id}/timeline`), each with time, channel, direction, summary and status.
- **+ Send message** (manage permission): SMS or email, a purpose, and either a published template or your own text (email needs a subject). Unavailable channels, such as WhatsApp when not approved, are greyed out with the server's reason. The server returns success even when it blocks a message, so the screen reads the result and says in plain words when a message was not sent (for example outside contact hours) and which other channels could be used.

**Known limits**
- Not yet: recording a debtor's reply, recording a posted letter and its delivery status, template publishing and the do-not-contact register screens (all have back-end endpoints already), and showing full message text in the timeline.

**Checked**
- 8 new tests (3 logic, 5 panel) pass; whole Debt Collection folder passes (62 tests); `tsc` reports nothing for these files.

**Not run**
- The panel in a browser against the running back end, and an actual send (needs a configured sender).

## 0534 — Debt Collection: legal handover panel on a case

**What changed (front end only; no back-end change)**
- A **Legal handover** panel in the case detail, using the existing handover API. It shows each handover for the case: agreement type, status (draft, in review, approved, transferred, cancelled), who prepared and approved it, package version, whether prescription has been reviewed, the Legal matter number and status once transferred, and any return or cancel reason.
- **+ Start handover** (manage; not offered while one is open): agreement type, where the creditor's authority is recorded, notes.
- Draft: **Record prescription review** (note required), **Check readiness** (lists "Must fix" and "Check" items), **Submit for review**. In review: **Approve** and **Return to draft** (supervisor only). Approved: **Transfer to Legal** and **Return to draft** (supervisor only). **Cancel handover** (reason required) while open.
- The server returns success when a blocking finding stops a step; the screen reads that and shows the findings with "Not done yet". The server's message is shown for failures such as "approver must differ from the preparer".

**Known limits**
- Not yet: choosing evidence to include (a new draft is created with none, so the readiness check may ask for it), editing a draft's details, viewing the transfer package and its hash, the history view, recording the status reported by Legal Practice.
- The screen cannot tell who the preparer is, so it still shows Approve to the preparer; the server refuses it.

**Checked**
- 11 new tests (3 logic, 8 panel) pass; whole Debt Collection folder passes (73 tests); `tsc` reports nothing for these files.

**Not run**
- The panel in a browser against the running back end, and a real handover through to Legal Practice.

## 0535 — Debt Collection: legal notices panel on a case

**What changed (front end only; no back-end change)**
- A **Legal notices** panel in the case detail (above Legal handover), using the existing notice API. It lists each notice: type and template version, date sent, method, tracking number, delivery state and date, address used, and legal review state with the reviewer's note.
- **+ Record notice** (manage): type, template version, address and where it came from, method, date sent, tracking number (required for registered post), date the debtor defaulted if known.
- **Record delivery** (manage): delivered (date required), returned uncollected, or failed. A reminder says new delivery facts clear any earlier review.
- **Legal review** (supervisor only, and only once delivery facts exist): accept or reject with a note. The server insists the reviewer is a different person from the recorder and its message is shown if refused.
- For Section 129 notices the panel shows the server's date calculation, labelled advisory and not a legal ruling, warns when public holidays are not set up, and shows the caveat text.

**Known limits**
- Not yet: linking the notice to a letter already recorded in Communications (which would pre-fill address and delivery), attaching evidence, refreshing from that letter, and the notice history view.

**Checked**
- 9 new tests (3 logic, 6 panel) pass; whole Debt Collection folder passes (82 tests); `tsc` reports nothing for these files.

**Not run**
- The panel in a browser against the running back end.
- I did not check the advisory dates themselves; they come from the server and have not been reviewed by a lawyer.

## 0536 — Debt Collection: recovery ledger panel on a case

**What changed (front end only; no back-end change)**
- A **Recovery ledger** panel in the case detail (above Legal notices), using the existing ledger API: four totals (recovered net, principal recovered, fees owed, still owed per Invoicing), a warning when the case's own figure and Invoicing's differ, and the list of entries with date, type, source, reference, principal/fee split and a signed amount.
- **+ Record payment** (manage): amount, how paid, bank reference, optional part for fees. A note says the same bank reference is only counted once.
- **+ Charge fee** (manage): pick from approved fee rules; the amount is calculated by the server, never typed.
- **Reverse** on a payment (supervisor only, once per payment, reason required) and **Waive fees** (supervisor only, only while fees are owed, cannot exceed fees owed, reason required). Server messages are shown on failure.

**Known limits**
- Not yet: the case audit trail view, linking a payment to a promise to pay, and the fee-rule and allocation settings screens (next).

**Checked**
- 11 new tests (4 logic, 7 panel) pass; whole Debt Collection folder passes (93 tests); `tsc` reports nothing for these files.

**Not run**
- The panel in a browser against the running back end.

## 0537 — Debt Collection: fee rules screen

**What changed (front end only; no back-end change)**
- New section **Fee rules** under Setup in Debt Collection (visible to managers and supervisors), using the existing fee-rule API. Each rule shows code and version, description, amount (fixed or a percentage of the amount outstanding), dates, limits per case and per month, the stated legal basis, status, who approved it and any retirement reason.
- Supervisors can **draft** a rule (the legal basis is required, the percentage must be 0–100, the end date cannot precede the start), **approve** a draft (the server refuses the author, and its message is shown) and **retire** an approved rule with a reason. Until a rule is approved, it cannot be charged on a case.

**Not decided here**
- No fee amounts are loaded. The 2026 regulatory fee amounts still need a lawyer to confirm them before anyone drafts them.

**Known limits**
- Allocation settings and rules, and collector set-up, are not yet on screen (next).

**Checked**
- 9 new tests (3 logic, 6 screen) pass; whole Debt Collection folder and navigation tests pass; `tsc` reports nothing for these files.

**Not run**
- The screen in a browser against the running back end.

## 0538 — Debt Collection: allocation screen

**What changed (front end only; no back-end change)**
- New section **Allocation** under Setup in Debt Collection (visible to managers and supervisors), using the existing allocation API.
- **Automatic allocation** switch (off by default), the default way to choose a collector (fewest open cases, lowest portfolio value or in turn), and whether to move cases off collectors who are away or inactive. Supervisors can change these; everyone else sees them read-only.
- **Collectors**: each with level, team, current open cases against their limit, portfolio value, overdue tasks, leave dates and skills; supervisors can add or update one (picked from the company user list, so no IDs are typed), and deactivate or activate.
- **Routing rules**: listed in order with plain-words conditions; supervisors can add a rule (balance range, case age, needed team, skill or level, how to pick) and switch rules on or off.
- **Run an allocation**: choose the cases (no collector, collectors away or inactive, or everything held by one collector), **Preview** (changes nothing) shows who would get which case and which could not be placed and why; **Apply this plan** (supervisors) is only enabled after a preview of the same choice that has something to do, and then reports assigned, skipped and failed with any per-case problems.

**Known limits**
- Rules cannot yet be edited after creation or limited to case statuses from this screen (the API supports both); a collector's details are updated by choosing them again under Add or update.
- A manual single-case assignment already exists on the Cases screen; unchanged.

**Checked**
- 11 new tests (4 logic, 7 screen) pass; whole Debt Collection folder and navigation tests pass (157); `tsc` reports nothing for these files.

**Not run**
- The screen in a browser against the running back end, and an actual allocation run.

## 0539 — Collections Agency: configurable contact-hours rule

**What changed (Collections Agency only; off by default, so nothing changes until switched on)**
- The plan asks for contact restrictions to be a central, configurable compliance rule with its legal source recorded, not a hard-coded condition. This adds it as settings: switch on/off, earliest hour (default 6), latest hour (default 21), whether Sundays are allowed (default no), the time zone (default Africa/Johannesburg), a source note, and a "verified by counsel" flag.
- `GET/PUT /api/v1/collections-agency/contact-rules` (PUT needs ADMIN; invalid hours or an unknown time zone are refused with a plain message).
- `GET /api/v1/collections-agency/contact-rules/check?at=<time>` answers "may a debtor be contacted at this moment (default now)?" with `allowed` and a reason, using the configured zone. Contact is allowed from the earliest hour up to and including the latest hour on the dot.
- Migration V1186 (re-runnable) holds the settings per tenant.

**Not decided here**
- The 06:00, 21:00 and Sunday values come from the plan's reading of the Council for Debt Collectors' published FAQ. They are only defaults; counsel should confirm them and the source before the rule is switched on, then tick "verified by counsel".
- Public holidays are not treated as restricted days.

**Known limits**
- The rule is a check only: nothing yet calls it automatically and no screen shows it. The agency contact log records the date of a contact but not a time, so it cannot judge contacts already logged; recording a time on a contact, and calling this check before sending, are the next steps.

**Checked**
- `CollAgencyContactHoursRulesTest` (6 tests: off by default, boundaries at 06:00 and 21:00, before and after, Sundays, the configured zone against UTC, settings validation) compiled and passed.
- V1186 applied twice to scratch PostgreSQL 16; the settings upsert works and the database rejects an earliest hour after the latest.
- Parse-level check of the new service and controller: clean.

**Not run**
- Maven compile and Spring start; the service's SQL was run by hand, not through the service; the endpoints against a running app.

## Patch 0540: contact time on the agency contact log, and the contact-hours screen

**What changed**
- A contact can now be logged with an optional time of day (migration V1187, nullable `contact_time`). Callers that send only a date behave as before: the old `record(...)` overloads still exist and pass no time.
- The contact trail returns `outOfHours` and `outOfHoursReason`. They are set only when the rule is on and a time was logged. A contact outside the hours is flagged, not refused, because the log must say what happened.
- New `GET /api/v1/collections-agency/contact-rules/out-of-hours?from=&to=` (manage or admin) lists logged contacts that broke the rule, last 30 days by default. It is empty while the rule is off.
- New agency screen "Contact hours" (Setup): view and, for administrators, change the rule, see the unconfirmed-by-lawyer warning, and see the flagged contacts. The contact form has a time field and the trail shows the time and a red flag.
- The rule can now judge a local date and time as well as an instant (`checkLocal`).

**Known limits**
- Contacts logged before this patch, or with a date only, cannot be judged and are not listed.
- The logged time is taken as local time in the rule's zone.
- The hour values are still not confirmed by a lawyer.

**Checked**
- `CollAgencyContactHoursRulesTest`: 7 pass.
- vitest for the agency folder: 10 pass; `tsc` reports nothing for the agency files or the navigation file.
- Syntax check of the changed Java files.
- The migration statement was run twice on a scratch Postgres table and the out-of-hours date and time filter ran; the migration file was not run through Flyway.

**Not run**
- Maven compile (entity, service, controller and DTO changes), Spring start, the endpoints, and a browser check of the screen and the form.

## Patch 0541: client mandate with dates, settlement limits and scope

**What changed**
- A creditor client can now have a mandate: start and end date, what it covers, the lowest settlement it accepts (percent of the balance), the longest payment plan (months), and the reference of the signed document (migration V1188, table `collagency_mandates`).
- Saving a mandate ends the previous one and records a new one, so the history is kept. Only one is current per client.
- Limits are checked only when the mandate is marked enforced, and enforcing needs the signed reference. With no mandate, or an unenforced one, nothing changes.
- When enforced: a placement batch dated outside the mandate is refused, and a payment plan is refused if the mandate has ended, if it collects less than the minimum settlement, or if it runs longer than the longest plan. Refusals are 409 `OUTSIDE_MANDATE` with the reason.
- New endpoints under `/api/v1/collections-agency/clients/{clientId}/mandate`: current with status (not started, in force, ends within 30 days, expired), replace (admin only), history.
- New "Mandate" tab on the client page.

**Known limits**
- A refused plan has no override. To go below the limit, an administrator changes the mandate first, which is recorded.
- Settlements on the debtor account other than payment plans are not checked.
- Scope is free text and is not enforced.
- The check uses the debtor's current balance, not the original amount.

**Checked**
- `CollAgencyMandateRulesTest`: 7 pass.
- vitest for the agency folder: 20 pass; `tsc` reports nothing for the agency files.
- Syntax check of the new and changed Java files.
- The migration was run twice on scratch Postgres; one current mandate per client and the date check both hold.

**Not run**
- Maven compile, Spring start, the service SQL through the service, the endpoints, and a browser check.

## Patch 0542: creditor trust statement in the client portal

**What changed**
- New portal endpoint `GET /api/v1/collections-agency/portal/clients/{clientId}/statement?from=&to=` (default: this month so far). It returns the balance held at the start, each movement with a running balance, the balance held at the end, and totals received, reversed and paid to the client. Access is the same grant check as the other portal reads.
- The statement is built by a pure class, `CollAgencyStatementRules`, from the same trust ledger rows the portal already lists. Opening plus received, less reversed and paid, equals closing.
- The client portal page now has a Statement section with a period picker, a Last month button and Print. The screen refuses to show a statement whose figures do not add up.
- Fix: the existing portal list called a reversal "Remittance paid to you" (a gap left by patch 0529's reversal type). It now says "Payment reversed".

**Known limits**
- The account reference on a line is shown only for debtor accounts that are still active.
- Money held is treated as the ledger balance: receipts less reversals less payments to the client. Commission is taken inside each payment to the client, so the statement does not list commission as a separate line.
- There is no PDF; Print uses the browser.
- Only the portal side. Staff see the same ledger in the trust tab.

**Checked**
- `CollAgencyStatementRulesTest`: 5 pass.
- vitest for the portal folder: 8 pass; `tsc` reports nothing for the agency files.
- Syntax check of the changed Java files.

**Not run**
- Maven compile, Spring start, the endpoint, and a browser check of the page or printing.

## Patch 0543: overpayment tracking on agency debtor accounts

**What changed**
- A debtor payment above the balance owed is now recorded. Before, the balance stopped at zero and the excess was lost from the account while it still went into the client's trust balance. Each receipt now carries the excess it contained (`overpaid_amount`) and the account holds the running total (migration V1189). Existing rows start at zero.
- Reversing a receipt that carried an excess puts back only the part that was applied to the balance, and takes the excess off the account. A reversal of an ordinary receipt behaves as before.
- New `GET /api/v1/collections-agency/overpayments` lists accounts holding an excess, largest first. Responses for debtor accounts and trust transactions carry `overpaidAmount`.
- Screens: a warning panel on the client's Trust Ledger tab, and a line on the debtor account page.

**Known limits**
- The excess stays inside the client's trust balance. A remittance still includes it, and commission is still worked out on it. There is no refund step yet. Settle it with the debtor before remitting. How to treat commission on an excess, and how a refund to the debtor should be recorded in trust, are decisions for you and your accountant.
- Overpayments made before this patch were never recorded and are not reconstructed.
- Every debtor payment goes through one service method (the only caller of `applyPayment`), so no payment path escapes the tracking.

**Checked**
- `CollAgencyOverpaymentRulesTest`: 4 pass.
- vitest for the agency folder: 32 pass; `tsc` reports nothing for the agency files.
- Syntax check of the changed Java files.
- The migration ran twice on scratch Postgres and its check rejects a negative amount.

**Not run**
- `CollAgencyDebtorAccountTest` with the three new tests (entity classes do not compile in my workspace), Maven compile, Spring start, the endpoint, and a browser check.

## Patch 0544: portfolio import with checks and reconciliation

**What changed**
- Placement batches could only be typed in one debtor at a time. The Placement Batches tab now has "Import from spreadsheet": choose a CSV file or paste the rows, and columns are matched by their usual names (account number, debtor name, balance, cell, email, and so on). Amounts such as "R1 234,50" and dates such as 05/03/2026 are read.
- "Check the file" calls the new `POST .../placement-batches/preview`, which reports, per row: a missing name, a bad amount, a reference used twice in the file, and a reference already placed for this client (all errors that block placing). Missing references, missing contact details, a bad email and a future debt date are warnings.
- Staff can type the number of accounts and the total from the client's cover note. The screen and the server both refuse a batch that does not match them.
- `POST .../placement-batches` takes optional `statedCount`, `statedTotal` and `verify`. When any is sent, the same checks run before anything is created and a failure is 409 `BATCH_DOES_NOT_RECONCILE`. Without them the endpoint behaves as before, so the existing typed-in form is unchanged.

**Known limits**
- CSV only, not .xlsx. Save the spreadsheet as CSV first.
- Duplicate checking uses the account reference only. It does not compare debtor ID numbers or names, and it ignores references on deleted accounts.
- South African ID numbers are not validated.
- Nothing is saved from a failed check, and a placed batch cannot be undone here.

**Checked**
- `CollAgencyImportRulesTest`: 8 pass.
- vitest for the agency folder: 44 pass (import parsing 7, the import screen 5); `tsc` reports nothing for the agency files.
- Syntax check of the changed Java files with the DTOs on the path.

**Not run**
- Maven compile, Spring start, the endpoints, and a browser check with a real spreadsheet.

## Patch 0545: disputes and an optional hold on agency debtor accounts

**What changed**
- Flipping an account to DISPUTED left no record of who disputed it, why, when or how it ended. A dispute is now a record (migration V1190, table `collagency_disputes`): who raised it (debtor, client or someone else), what is disputed, the date, and later the outcome and the reason for it. An account can have one open dispute at a time.
- Raising a dispute moves the account to DISPUTED and remembers the status it was in. Resolving it with "the debt stands" puts the account back where it was (a payment plan stays active; PLACED becomes in progress). Resolving it as "returned to the client" returns the account to the client. A note is required to resolve. If staff moved the account on in the meantime, resolving does not change its status.
- Optional hold, off by default (`collagency_dispute_settings`): when an administrator switches it on, a new payment plan on an account with an open dispute is refused with 409 `ACCOUNT_ON_HOLD`. Recording contacts is deliberately never blocked, because the contact log must say what happened.
- Endpoints: raise and list per account, resolve, list all open disputes, read and change the hold setting (administrator).
- Screens: a Disputes panel on the debtor account (raise, resolve, history, a "do not pursue" notice), and a Disputes section in the sidebar listing every open dispute with the hold switch.

**Known limits**
- Two outcomes only. A debt that is reduced after a dispute is not handled here; the usual route is a credit note from the client and a fresh placement.
- Setting the status to DISPUTED by hand still works and creates no dispute record.
- Disputes that were raised before this patch have no record.
- Nothing yet reminds anyone about a dispute that has been open a long time, and no time limit is set for resolving one.

**Checked**
- `CollAgencyDisputeRulesTest`: 6 pass.
- vitest for the agency folder: 57 pass (disputes logic 4, panel 5, section 4); `tsc` reports nothing for the agency files.
- Syntax check of the new and changed Java files.
- The migration ran twice on scratch Postgres. The database refuses a second open dispute, a resolved dispute without an outcome and note, and an unknown "raised by".

**Not run**
- Maven compile, Spring start, the service SQL through the service, the endpoints, and a browser check.

## Patch 0546: prescription watch for agency debtor accounts

**What changed**
- A watch for old debts that may be time-barred. Off by default; with it off nothing is flagged and no behaviour changes. The number of years (default 3), the warning period (default 90 days), whether a payment from the debtor restarts the clock (default no), and the legal source are settings, not code, so your lawyer can confirm and change them (migration V1191). It cannot be switched on without a recorded source, and the screen says plainly that the values are unconfirmed until marked as confirmed by counsel and that this is a prompt to take advice, not a legal opinion.
- The date counted from is the latest of the original debt date, any interruption staff have recorded (for example the debtor acknowledged the debt in writing; a date and a note are required), and, only if the setting says so, the last payment that was not reversed.
- `GET /api/v1/collections-agency/prescription/watch` (manage or admin) returns open accounts with a balance that have passed the limit or are within the warning period, soonest first, and how many open accounts have no debt date and so cannot be checked. Also: settings (administrator to change), and record or list interruptions per account.
- Screen: "Prescription watch" in the sidebar with the settings, the list, and a form to record something that restarts the clock.

**Known limits**
- It does not decide whether a debt has prescribed, which depends on the kind of debt and on facts only a lawyer can weigh. It counts years from a date.
- It does not stop anyone from collecting on a flagged account. A hold like the dispute hold could be added once counsel says what should happen.
- Interruptions recorded by staff are trusted as entered. There is no approval step.
- Accounts without a debt date are only counted, not listed.

**Checked**
- `CollAgencyPrescriptionRulesTest`: 9 pass (bands, last day, leap day, interruptions, payment setting, unknown date).
- vitest for the agency folder: 69 pass (prescription logic 5, screen 7); `tsc` reports nothing for the agency files.
- Syntax check of the new Java files.
- The migration ran twice on scratch Postgres, the watch query ran there (closed and zero-balance accounts excluded, a reversed receipt ignored), and the database refuses 0 or 40 years.

**Not run**
- Maven compile, Spring start, the service through the service, the endpoints, and a browser check.

## Patch 0547: bank statement check for agency trust receipts

**What changed**
- Staff can load the trust account bank statement (CSV) and check that each recorded receipt really reached the bank. Nothing is switched on or changed for anyone who does not use it: it adds two tables (migration V1192) and posts nothing to any ledger or balance. It is evidence for checking, not a second ledger.
- Lines already loaded are skipped when the same file or an overlapping one is loaded again. A credit with the same amount as a receipt, where the receipt's reference appears on the statement line and only one receipt fits, is matched automatically. A credit with the same amount within 3 days and no other candidate is only suggested; staff confirm it. When two receipts could fit, nothing is guessed. Staff can also pick a receipt by hand (the amounts must be equal), undo a match, or mark a line as not a debtor payment (a reason is required).
- `GET /api/v1/collections-agency/bank/summary?bankBalance=` shows the amount the ledger says is held for all clients against the bank balance typed in, in words, with the bank credits not yet matched and the receipts with no bank line. `GET .../unverified-receipts` lists receipts with no bank line. Endpoints need manage or admin.
- Screen: "Bank statement check" in the sidebar.

**Known limits**
- Credits only. Remittance rows in the trust ledger are the gross amount while the bank payment to the client is net of commission, so money out is shown but not matched.
- A receipt that was reversed is left out of the receipts to match.
- The statement columns are read by name (date, description, reference, amount, or credit and debit). A bank file with other column names will say which are missing.
- The 3-day tolerance and the reference rule are fixed in code, not settings.
- The balance comparison is a check on the day: it does not allow for payments in transit.

**Checked**
- `CollAgencyBankMatchRulesTest`: 9 pass (exact, suggested, ties, wrong amount, debits, manual rules, repeated lines, balance difference).
- vitest for the agency folder: 82 pass (statement reading and labels 8, screen 6); `tsc` reports nothing for the agency files.
- Syntax check of the new Java files.
- The migration ran twice on scratch Postgres. The database refuses a repeated line, a matched line with no receipt, and an ignored line with no reason. The receipts-to-match query ran there: a matched receipt and a reversed receipt are left out.

**Not run**
- Maven compile, Spring start, the service through the service (import, match, summary), the endpoints, and a browser check.

## Patch 0548: case history on the Debt Collection case screen

**What changed**
- Each case now has a "Show history" section that lists every recorded change: what happened, who did it (or "System" for automatic changes), when, and the detail. It is closed by default and loads only when opened. A search box filters by event, person or detail. It is read-only.
- Front end only. The back end endpoint (`GET /api/v1/debtcollection/cases/{caseId}/audit`, read access or above) already existed and is unchanged, so there is nothing new to migrate or switch on.

**Known limits**
- It shows only what the back end records today: case opening, closing, write-off, status changes, assignment and allocation, next action, notes, balance refresh, invoice and contract links, payments, reversals, fees, waivers, and disputes. Notices, handovers, messages sent and promises to pay are not written to this trail yet, so they do not appear here; they are still visible in their own sections.
- Notes edits show only that the notes changed and how long they are, not the old and new text.
- No paging: the whole history of the case is loaded when opened.

**Checked**
- `audit.logic.test.ts` 4 pass and `HistoryPanel.test.tsx` 4 pass (nothing loaded until opened, newest first, "System" label, search, empty and error states).
- vitest for the debt collection folder: 121 pass; `tsc` reports nothing for these files.

**Not run**
- A browser check, and the endpoint against a running server.

## Patch 0549: case history now includes notices, handovers and promises to pay

**What changed**
- A new read-only endpoint, `GET /api/v1/debtcollection/cases/{caseId}/history` (read access or above), returns the case audit trail together with the events already kept for notices, handovers and promises to pay, newest first, each marked with where it came from. It writes nothing and changes none of the existing services, so no existing behaviour changes and there is no migration.
- The history section added in 0548 now uses it and shows plain-words labels for those events (for example "Notice recorded", "Handover approved", "Promise broken"). Requires 0548.

**Known limits**
- Messages sent to the debtor (emails, SMS, letters) are not in this list; they are in the Communications section. Fee rule changes and allocation settings are not case events and are not here.
- The list is capped at the latest 2000 events for one case.
- An event type this screen has no wording for is shown as plain words, not hidden.

**Checked**
- vitest `audit.logic.test.ts` and `HistoryPanel.test.tsx`: 10 pass (labels by source, newest first, search, empty and error states); `tsc` reports nothing for the debt collection files.
- Syntax check of the new Java files.
- The union query ran on scratch Postgres with stand-in tables: events of another tenant, of another case and legal events about anything other than notices or handovers were left out, and the rest came back newest first.

**Not run**
- Maven compile, Spring start, the endpoint, and a browser check. The query was run against stand-in tables with the same columns as the migrations, not through the service.

## Patch 0550: controlled manual status changes for Debt Collection cases

**What changed**
- A new per-tenant switch, "Control manual status changes", under Setup > Case rules. **Off by default**: with it off, staff can move a case to any status except Closed exactly as before, and nothing else changes (migration V1193 adds one small table).
- With it on, the "Advance Status" action only allows these moves: between Open, Demand sent and Payment plan active; to Settled only when nothing is outstanding; and from Settled back to Open. Dispute, legal handover, write-off and close cannot be chosen by hand, because each has its own action (which also needs its own permission and checks), and a case that is Disputed, Handed to legal, Written off or Closed cannot be moved by hand. The server refuses a blocked move with a sentence saying why and what to do instead (409, `STATUS_NOT_ALLOWED`), so the rule holds even if someone calls the endpoint directly. The Advance Status dialog shows only the allowed choices.
- Changing the switch needs DEBTCOLLECTION_ADMIN. `GET /api/v1/debtcollection/cases/{id}/allowed-statuses` returns what a person may choose.
- Moves made by the system itself (opening or resolving a dispute) do not go through this check and are unchanged.

**Known limits**
- Until the switch is turned on, the existing gap stays: Advance Status can set Written off, Handed to legal or Settled without the write-off, handover or balance checks. That is why it is worth turning on once you have tried it.
- The allowed moves are fixed in code, not editable per tenant, and there are no required fields per move (for example a reason). A settled case with a balance that later changes is not re-checked.
- The balance used is the case's stored total outstanding, which is refreshed on request; it is not recalculated at the moment of the move.

**Checked**
- `CaseTransitionRulesTest`: 6 pass, including one that walks every status pair and checks that "allowed" and "no problem" agree.
- vitest for the debt collection and navigation folders: 172 pass (picker logic 2, Case rules screen 3); `tsc` reports nothing for these files.
- Syntax check of the new and changed Java files.
- The migration ran twice on scratch Postgres, and the switch's upsert ran there, on then off.

**Not run**
- Maven compile, Spring start, the endpoints, and a browser check. `DebtCollectionCaseService` has a new constructor dependency; I found no test that builds it by hand, but only the Maven run will confirm.

## Patch 0551: two-person write-off for Debt Collection (off by default)

**What changed**
- A second switch under Setup > Case rules: "Write-offs need a second supervisor". **Off by default**: with it off, a supervisor writes a case off directly exactly as before. Migration V1194 adds one column and a requests table; it needs 0550 (V1193).
- With it on, the Write Off dialog becomes "Request Write Off" (amount not above what is owed, a reason of at least 5 characters). The request waits on the case under "Write-off requests". A different supervisor (DEBTCOLLECTION_ADMIN) approves, which carries out the write-off and records it in the case history as before, or declines with a reason. The person who asked can cancel (the endpoint exists; there is no cancel button yet).
- The same person cannot approve their own request, unless nobody else holds DEBTCOLLECTION_ADMIN; then it is allowed and written to the audit trail as a sole-approver exception, using the shared separation-of-duties check other modules use. Approval re-checks the case: it must not be closed or written off meanwhile, and the amount must still be no more than what is owed.
- With the switch on, the direct write-off endpoint and the Advance Status action both refuse "Written off" (409 `APPROVAL_REQUIRED`), so the rule cannot be walked around. Only one request can wait per case.
- Endpoints (all supervisor): `POST /cases/{id}/write-off-requests`, `GET /cases/{id}/write-off-requests` (read access too), `GET /write-off-requests/pending`, `POST /write-off-requests/{id}/approve | reject | cancel`.

**Known limits**
- This is the module's own two-person step, not the shared approvals engine with routing and multi-step chains. It does what the Fuel and Warehousing approvals do. Moving to the engine, with amount-based approvers, would be a later change.
- No amount thresholds: every write-off needs approval once the switch is on. There is no settlement or discount approval yet.
- Anyone with DEBTCOLLECTION_ADMIN can approve; there is no separate approver permission, and the approver list is not narrowed by amount.
- There is no list of all waiting requests in the screens yet (the endpoint exists); they appear on each case. No notification is sent to the approver.
- A case that is partly recovered between request and approval is checked only against the amount still owed.

**Checked**
- `WriteOffApprovalRulesTest`: 6 pass (valid request, finished cases, amount rules, reason, re-check at approval, declining).
- vitest for the debt collection folder: 139 pass (write-off logic 5, requests panel 5, Case rules screen 4 including that the two settings do not overwrite each other); `tsc` reports nothing for these files.
- Syntax check of the new and changed Java files, which found and fixed a name clash with Spring's `@RequestBody` in the new controller.
- The migration ran twice on scratch Postgres. The database refuses a second waiting request for a case, a zero amount, and a decided request with no decision time; both switches default to off.

**Not run**
- Maven compile, Spring start, the service (including the approval and the separation-of-duties check), the endpoints, and a browser check. `DebtCollectionCaseService.writeOff` now has a check and a new `writeOffApproved` method; the existing `DebtCollectionCaseControllerTest` mocks the service, so I expect it to be unaffected, but only the Maven run will confirm.

## Patch 0552: overdue invoices without a case (Debt Collection intake)

**What changed**
- A new screen, "Overdue, no case", under Collections (managers and supervisors). It lists customers who have invoices overdue by at least a chosen number of days (default 30) and no open case, largest amount first, with the number of invoices, the oldest invoice's age and the amount overdue. An optional "owing at least" amount filters small balances out.
- Opening a case is still a person's decision: "Open case" asks for confirmation, saying what the case will cover, then uses the existing "open for customer" action. **Nothing opens automatically, nothing is scheduled, and no migration or setting is added**, so nothing changes for anyone who does not use the screen.
- The list leaves out customers who already have an open case, and any invoice already on a case. It tells you what it could not list: outstanding invoices with no customer (walk-in), and invoices with no due date (cannot be called overdue). When more than 200 customers match, it shows the largest 200 and says so.
- `GET /api/v1/debtcollection/intake/overdue?minDaysOverdue=&minBalance=` (manage or admin). Read-only.

**Known limits**
- The case opened takes every outstanding invoice of the customer, including invoices not yet overdue (the screen says so before you confirm). Choosing which invoices go on the case is possible only through the case's own invoice-linking after it is opened.
- "Open case" here means any case that is not Closed, as the existing open-for-customer check does, so a customer whose last case was written off or settled is not suggested again until that case is closed.
- It is a list to work from, not a scheduled sweep. There is no automatic opening, no duplicate-guard beyond the open-case rule, and no import. Amounts use the invoice total less payments and credit notes as invoicing reports them.
- Customer names are looked up one by one for up to 200 customers, which is fine at normal sizes but not tuned for very large books.

**Checked**
- `IntakeRulesTest`: 6 pass (grouping and order, not-yet-overdue invoices, customers and invoices already covered, minimum days and amount, due today, walk-in and missing due date).
- vitest for the debt collection and navigation folders: 191 pass (intake logic 4, screen 4); `tsc` reports nothing for these files.
- Syntax check of the new Java files.
- The two queries that find invoices and customers already covered ran on scratch Postgres: a closed case, a deleted case and another tenant's case were not counted.

**Not run**
- Maven compile, Spring start, the service against real invoices and customers, the endpoint, and a browser check.

## Patch 0553: prescription watch for Debt Collection cases

**What changed**
- A watch for old debts that may be time-barred, as built for the agency in 0546 but for internal cases. **Off by default**: with it off nothing is flagged and nothing changes. The number of years (default 3), the warning period (default 90 days), whether a payment from the debtor restarts the clock (default no) and the legal source are settings, not code, so your lawyer can confirm and change them (migration V1195). It cannot be switched on without a recorded source, and the screen says the values are unconfirmed until marked as confirmed by counsel and that this is a prompt to take advice, not a legal opinion.
- The date counted from is the latest of: the oldest due date among the case's invoices that are still outstanding; any interruption staff have recorded (a date and a note are required, for example the debtor acknowledged the debt in writing); and, only if the setting says so, the last payment on the case that has not been reversed.
- Screen: Setup > Prescription watch, with the settings, the cases past the limit or within the warning period (soonest first), and a form on each row to record something that restarts the clock. Cases with no invoice date to count from are only counted, with a note.
- Endpoints: `GET/PUT /api/v1/debtcollection/prescription/settings` (change needs DEBTCOLLECTION_ADMIN), `GET .../prescription/watch` (manage or admin), `POST/GET .../cases/{id}/prescription-events`.

**Known limits**
- It does not decide whether a debt has prescribed, which depends on the kind of debt and on facts only a lawyer can weigh. It counts years from a date. It does not stop anyone collecting on a flagged case.
- The date counted from uses invoices that are still outstanding, so it reflects the oldest invoice still owed, not necessarily the oldest invoice ever linked. A promise to pay or a payment plan is not counted as an interruption unless staff record it, because whether it counts is a legal question.
- Interruptions recorded by staff are trusted as entered; there is no approval step. Interruptions are not yet shown on the case itself.
- One period for the whole tenant: it does not vary by kind of debt.

**Checked**
- `PrescriptionRulesTest` (copied from the agency rules, renamed): 9 pass.
- vitest for the debt collection and navigation folders: 203 pass (prescription logic 5, screen 7); `tsc` reports nothing for these files.
- Syntax check of the new Java files.
- The migration ran twice on scratch Postgres, and the watch's case query ran there against stand-in tables: a closed case, a case with nothing outstanding, a deleted case and another tenant's case were left out, and a payment that had been reversed was ignored when finding the last payment.

**Not run**
- Maven compile, Spring start, the service against real invoices (the due-date lookup through invoicing), the endpoints, and a browser check.

## Patch 0554: possible duplicate cases (Debt Collection)

**What changed**
- A new screen, "Possible duplicates", under Collections (managers and supervisors). It lists open cases that may be the same debtor opened more than once: cases that share a customer, an email address, a phone number, or a name. Emails are compared ignoring case and spaces, and phone numbers the way opt-outs are (so "082 123 4567" and "+27 82 123 4567" match). Names are compared ignoring case, punctuation and word order. Cases linked by a chain of matches appear in one group.
- Each group shows why the cases were linked, the combined amount outstanding, and whether the match is likely (a shared customer, email or phone) or weak (a shared name only, marked "check before acting"). Strong groups come first, then the largest.
- **Read-only.** It merges nothing, changes nothing and sends nothing; there is no migration and no setting, so nothing changes for anyone who does not open the screen. `GET /api/v1/debtcollection/cases/possible-duplicates` (manage or admin).

**Known limits**
- It is a pointer, not a merge: to combine or close cases, open them from the Cases screen. There is no merge, and no way yet to mark a pair as "checked, not a duplicate", so a true pair of cases for one customer keeps appearing.
- Name matching is exact after tidying, so spelling differences or "Acme" against "Acme Pty Ltd" are not matched by name (they can still match on email or phone). Two different people with the same name are shown as a weak match.
- Only open cases (not Closed, not deleted) are compared. It shows at most 200 groups and says so.
- A customer should not be able to have two open cases through the normal "open for customer" action; this finds the ones created by hand or with different customer links.

**Checked**
- `DuplicateRulesTest`: 6 pass (name tidying, shared email and phone including different phone formats, weak name matches, chains forming one group, shared customer and blank contacts, ordering).
- vitest for the debt collection and navigation folders: 209 pass (logic 3, screen 3); `tsc` reports nothing for these files.
- Syntax check of the new Java files.

**Not run**
- Maven compile, Spring start, the service query against a database, the endpoint, and a browser check. The query only reads columns already used elsewhere in the module.

## Patch 0555: "My work" list (Collections Agency)

**What changed**
- A new screen, "My work", at the top of the agency's Portfolio section (managers and administrators). It lists the debtor accounts that need attention today and why, most urgent first: an open dispute; a broken promise to pay (the promised date has passed and no receipt has come in since the promise was logged); a promise due within 2 days; an account never contacted 3 or more days after placement; and an account with no contact for 14 days or more (the number of days can be changed on the screen).
- An account appears once, under its most pressing reason; its other reasons are listed with it. Accounts that are settled, returned, written off or closed, and accounts with nothing owing, are left out. An account with an open dispute shows only the dispute, because chasing it is paused until the dispute is dealt with.
- "My accounts" shows accounts assigned to the collector profile linked to your user; "All accounts" shows everyone's. If your user is not linked to a collector profile the screen says so instead of showing an empty list.
- **Nothing is stored.** The list is worked out each time from the contact log, trust receipts and disputes. There is no migration and no setting. `GET /api/v1/collections-agency/my-work?scope=mine|all&staleDays=14`.

**Known limits**
- A promise counts as kept if any receipt (not reversed) was recorded on or after the day the promise was logged, whatever its amount. A part payment therefore clears a broken promise.
- Only the latest promise to pay is looked at. Debtor accounts have no "next action" date, so a follow-up agreed outside a promise is not tracked.
- Contact hours and the prescription watch are not applied here; this is a to-do list, not a rule check.
- Shows at most 500 accounts and says so. The 3-day and 2-day thresholds are fixed in code; only the stale-contact days can be changed on the screen.

**Checked**
- `CollAgencyWorkRulesTest`: 9 pass (reason order, dispute pause, broken and due promises, part payments, never contacted, stale contact, terminal and zero-balance accounts, sorting).
- The service query ran on scratch Postgres with stand-in tables: it returned the latest promise, last contact, last receipt and open dispute per account, left out a closed account and another tenant's account, and the collector filter returned only that collector's account.
- vitest (logic 4, screen 4) pass; `tsc` reports nothing. Syntax check of the new Java files.

**Not run**
- Maven compile, Spring start, the query against the real tables (the stand-ins use the column names found in the module's migrations and entities), the endpoint, and a browser check.

## Patch 0556: allocation of unassigned accounts (Collections Agency)

**What changed**
- A new screen, "Allocation", in the agency's Portfolio section (managers and administrators). It lists debtor accounts that have no collector and proposes one for each, spreading them by current workload: the largest balances are given out first, each to the collector with the fewest open accounts (ties go to the lower balance, then the name). It shows what each collector has now, would receive, and would have after.
- Nothing changes until you press "Assign". The server then works the proposal out again from the current data and fills only accounts that still have no collector, so an account someone assigned in the meantime is never moved. `GET /api/v1/collections-agency/allocation/preview` and `POST /api/v1/collections-agency/allocation/apply` (manage or admin).
- A collector whose recorded registration expiry date has passed is left out and named on the screen. A collector with no expiry recorded is not restricted. This is a check of the date held on the collector, not a statement about whether anyone is registered.
- No migration and no setting; nothing changes for anyone who does not use the screen.

**Known limits**
- Workload means number of open accounts, then balance. Debt age, client, region and collector skill are not considered, and there are no rules to edit.
- Assignments made here are not written to a history; the account only shows its collector. (The existing single "assign" action also keeps no history.)
- Shows and assigns up to 1000 accounts at a time (largest first) and says so; press Assign again for the rest.
- Accounts already assigned to a collector who is no longer active are not treated as unassigned.

**Checked**
- `CollAgencyAllocationRulesTest`: 7 pass (even spread, busier collectors get fewer, largest first, expired registration left out, no eligible collector gives a message rather than a guess, nothing to do, same input gives same answer).
- On scratch Postgres with stand-in tables: the workload query counted open accounts and balance per collector, and the unassigned query left out a closed account and another tenant's. The update statement was run but its row counts were not inspected.
- vitest for the agency and navigation folders: 142 pass (logic 3, screen 5); `tsc` reports nothing. Syntax check of the new Java files.

**Not run**
- Maven compile, Spring start, the query against the real tables, the endpoints, and a browser check.

## Patch 0557: waiting write-off requests and Cancel (Debt Collection)

**What changed**
- A new screen, "Write-off requests", under Collections (administrators). It lists every write-off request waiting for a decision across all cases, oldest first, with the case number, debtor, amount requested against amount outstanding, the reason, and how many days it has waited. A supervisor can approve or decline from the list without opening the case. Approve and decline behave as before (the person who asked cannot approve their own request unless nobody else could; declining needs a reason). `GET /api/v1/debtcollection/write-off-requests/pending-with-case`.
- A "Cancel my request" button, on the list and on the case, shown only to the person who made the request while it is still waiting. This uses the cancel action that already existed on the server, which already refuses anyone else.
- No migration and no setting. Nothing changes unless write-off approval is switched on.

**Known limits**
- Cancel needs administrator access, the same as asking for a write-off, so it appears only for administrators.
- No notification is sent when a request is made or decided; supervisors see it only by opening the screen.
- A request cannot be edited; cancel it and ask again.

**Checked**
- vitest for the debt collection and navigation folders: 217 pass (new: logic 2, list screen 5, case panel 1); `tsc` reports nothing.
- The list query ran on scratch Postgres with stand-in tables: it returned only the waiting request for the right tenant, joined to its case, and left out an approved one and another tenant's.
- Syntax check of the changed Java files.

**Not run**
- Maven compile, Spring start, the query against the real tables, the endpoint, and a browser check.

## Patch 0558: do-not-contact register screen (Debt Collection)

**What changed**
- A new screen, "Do not contact", under Collections (managers and administrators). It shows the register that the server already kept, which until now had no screen: each email address or phone number, the channel it applies to (all channels, SMS, email, letter or WhatsApp), the reason, who added it and when. It can be searched by contact or reason.
- Staff can add an entry (an email or phone number, a channel, and a reason of at least 5 characters). The form checks that an email has an @ and a dot, and that a phone number has at least 7 digits, before it can be sent.
- A supervisor (administrator) can lift an entry, with a reason. The server keeps the history; lifted entries drop off this list.
- Front end only. No migration, no setting and no change to the server: it uses the existing `GET/POST /api/v1/debtcollection/communication-opt-outs` and `POST .../{id}/revoke`.

**Known limits**
- Only active entries are listed; lifted ones, and who lifted them and why, are not shown on this screen.
- Entries are not linked to a debtor or case; they are by contact. To see whether a particular case is affected, check the case's communications.
- The screen does not import a list of opt-outs.
- Whether an opt-out must apply to calls and in-person contact is not covered; the register governs the channels the system sends on. Counsel should confirm the policy.

**Checked**
- vitest for the debt collection and navigation folders: 227 pass (new: logic 5, screen 5); `tsc` reports nothing.

**Not run**
- Anything on the server (nothing there changed), and a browser check.

## Patch 0559: record replies and posted letters on a case (Debt Collection)

**What changed**
- On each case, under Communications, three new things for managers and administrators:
  - "+ Record a reply": log a debtor's reply received by SMS, email, WhatsApp or letter (who it came from, what was said). The server already treated an opt-out word in an SMS or WhatsApp reply as a do-not-contact request and raised a review item; the screen now tells the user that can happen.
  - "+ Record a posted letter": log a letter staff sent by post, registered post, courier or hand delivery (purpose, address, subject, optional tracking reference and summary). It only records the letter; nothing is sent. Registered post and courier show a reminder to add the tracking reference.
  - "Letters waiting for a result": sent letters with no result yet, each with Delivered and Returned buttons.
- Front end only. It uses the server's existing `POST /cases/{id}/communications/inbound`, `.../letters` and `POST /communications/{id}/delivery-status`. No migration, no setting, nothing changes for anyone who does not use them.

**Known limits**
- The reply and letter are stamped with the time they are saved; the forms do not let you enter an earlier date received or sent.
- A letter cannot be linked to a stored copy or proof of posting from here (the server accepts an evidence link; this form does not offer one).
- A letter's result can be Delivered or Returned only; there is no way to undo it.
- A letter appears in "waiting for a result" only while its status is Sent.

**Checked**
- vitest for the debt collection folder: 192 pass (new: logic 4, panel 5); `tsc` reports nothing.

**Not run**
- Anything on the server (nothing there changed), and a browser check.

## Patch 0560: message templates screen (Debt Collection)

**What changed**
- A new screen, "Message templates", in the Setup section of Collections. It shows the latest version of each template the server already kept (code, channel, version, text), with a "Versions" button to read earlier wording. Anyone with Debt Collection access can read it.
- Administrators can publish a template (a code, a channel of SMS, email or letter, a subject for email, and the text) or press "New version" to start from an existing one. Publishing an existing code creates the next version; earlier versions are kept, as the server already did.
- The form checks the placeholders before publishing and shows an example with sample values filled in, so a mistyped placeholder is easy to see. Allowed: `{{debtorName}}`, `{{caseNumber}}`, `{{totalOutstanding}}`, `{{openedDate}}` and `{{custom.anything}}`. The server applies the same rule and remains the final check.
- Front end only. It uses the existing `GET/POST /api/v1/debtcollection/communication-templates` and `.../{code}/versions`. No migration, no setting, no server change.

**Known limits**
- A template cannot be deleted, switched off or edited in place, only superseded by a new version (the server's design).
- The code is saved in capitals; a code that already exists on another channel is refused by the server with its message.
- Letter templates can be published here, but whether a letter is built from a template depends on the letter workflow, which is not changed by this patch.
- The wording itself is not checked for compliance. The screen says so, because that review belongs to whoever is responsible for it.

**Checked**
- vitest for the debt collection and navigation folders: 245 pass (new: logic 4, screen 5); `tsc` reports nothing.

**Not run**
- Anything on the server (nothing there changed), and a browser check.

## Patch 0561: link a collector profile to your user (Collections Agency)

**What changed**
- The "My work" list (patch 0555) shows "My accounts" only for the collector profile linked to your user, but nothing in the screens could create that link (the server stored a user on a collector, yet no screen set it). The Collectors page now has "Link to me" on a profile with no user, and "Unlink user" on one that has one. A linked profile shows "Linked to you" or "Linked to a user".
- A person can be linked to only one active collector profile; a second attempt is refused with a message saying to unlink the first. `POST /api/v1/collections-agency/collectors/{id}/link-me` and `.../unlink` (manage or admin).
- No migration. The `user_id` column already existed. Nothing changes for anyone who does not press the buttons.

**Known limits**
- You can link only yourself. An administrator cannot link another person to a profile; for that, the user would have to sign in and press "Link to me" themselves.
- Any manager or administrator can unlink any profile.
- The link is not written to a history.
- A user who is linked to a profile that is later deactivated or deleted shows no accounts under "My accounts".

**Checked**
- The link and unlink SQL ran on scratch Postgres with a stand-in table: it found the other profile already linked to the same user, and cleared a link, returning one row.
- vitest for the agency folder: 103 pass (the Collectors page had no test before; 5 new, covering the list, expired registration, linking, unlinking and the refusal message). `tsc` reports nothing. Syntax check of the new Java files.

**Not run**
- Maven compile, Spring start, the endpoints, and a browser check.

## Patch 0562: tests for the agency Profile and Commission invoices screens

**What changed**
- Tests only. No screen, server or data change. Two existing agency screens had no tests: the agency Profile screen and the Commission invoices list on a client.

**What the tests cover**
- Profile: the form fills from the saved profile; with no profile it starts at a 15% default commission and cannot be saved without an agency name; saving sends the edited values; a server error message is shown.
- Commission invoices: the empty state; the request made for a client; "Record payment" appears only while a balance is owing; the payment amount starts at the balance and is sent as entered; a server refusal is shown.

**Worth knowing (not changed here)**
- The record-payment box does not check the amount in the browser (for example, more than the balance or zero); it relies on the server to refuse it. The test confirms the server's message is displayed.
- The Profile screen reads the saved profile once; if the profile is saved from another browser, this screen shows the old values until it is reloaded.

**Checked**
- vitest: 9 new tests pass; `tsc` reports nothing.

**Not run**
- A browser check, and the server side (not touched).

## Patch 0563: edit allocation rules (Debt Collection)

**What changed**
- Allocation routing rules could be created and switched on or off, but not changed; to fix a rule you had to make a new one. Each rule on the Allocation screen now has an "Edit" button (administrators). It fills the rule form with the saved values; "Save changes" updates the rule through the server's existing `PUT /api/v1/debtcollection/allocation/rules/{id}`.
- The case statuses a rule is limited to are not shown on the form. Editing sends the rule's existing statuses back unchanged, so editing a name or balance does not silently clear them.
- Front end only. No migration, no setting, no server change. Managers (not administrators) still see the rules read-only.

**Known limits**
- The screen still cannot set or change a rule's case statuses (it could not on creation either); a rule created here applies to every status.
- Editing a rule's order does not check clashes in the browser; the server refuses a duplicate order and its message is shown.
- Editing a rule does not move cases already allocated; it affects only later allocation runs, which you can preview first.

**Checked**
- vitest: 14 pass for the allocation screen and logic (new: editing keeps statuses and uses the update call, no Edit button for non-administrators, saved rule to form); `tsc` reports nothing.

**Not run**
- A browser check; the server side (not touched).

## Patch 0564: handover evidence choice and package view; server check on evidence (Debt Collection)

**What changed**
- On a draft handover to Legal Practice, "Choose evidence" lists the documents kept on that case (name, type, size) with tick boxes, and "Save evidence choice" attaches the ticked ones. Until now every handover was created with no evidence, even though the server supported it and the package lists the evidence references. The draft's agreement type, creditor authority note and notes are sent back unchanged. A chosen document that has since gone from the case is left out when saving, and the screen says so.
- "View package" (managers and administrators), once a package has been built by submitting, shows the frozen package exactly as Legal Practice receives it, with its version and SHA-256 checksum, and a reminder that it contains personal information.
- **Server check (the one back-end change):** when a handover is created or a draft edited, every evidence id named must be evidence kept on that same case; otherwise the request is refused with a message. Before, the server accepted any id, and the package then listed it for Legal Practice to pull, so a hand-made request could name another case's document. The screen only ever offers the case's own documents, so normal use is unaffected. No migration and no setting.

**Known limits**
- The check applies when the draft is saved. Handovers saved before this patch are not re-checked.
- Evidence ids are validated against what the evidence service lists for the case; a document removed after being attached is not detected until the draft is next saved.
- The package is shown as raw JSON, not a formatted document, and cannot be downloaded or printed from here.
- Whether the right documents were chosen is still the reviewer's judgement; the readiness check only needs either an authority note or at least one document.

**Checked**
- `HandoverEvidenceRulesTest`: 5 pass (own evidence passes, another case's flagged, nothing requested, no evidence on the case, null id).
- vitest for the debt collection folder: 216 pass (new: logic 6, screen 6; the existing handover panel tests still pass); `tsc` reports nothing. Syntax check of the changed Java files.

**Not run**
- Maven compile (the service gains an `EvidenceFacade` dependency; the module already depends on `evidence`, and no test builds this service by hand), Spring start, the endpoints, and a browser check. The package is read from the existing endpoint and its checksum from the `X-Package-Sha256` header, which the browser can read only if the server's CORS setup exposes it; if it does not, the screen falls back to the checksum stored on the handover.

## Patch 0565: settlement offers, approved by a second supervisor (Debt Collection)

**What changed**
- A manager can make a **settlement offer** on a case: the debtor pays a lower amount in full and final settlement, with a date the offer is open until and a reason. The offer must be below the balance, the date cannot be in the past or more than 365 days away, and a reason of at least 5 characters is needed. Only one waiting or approved offer can exist on a case at a time.
- A supervisor with administrator access approves or declines it (declining needs a reason). **The person who made the offer cannot approve it** unless nobody else could; that case is recorded as a sole-approver exception through the same separation-of-duties check used for write-offs. The person who made a waiting offer can withdraw it.
- Once approved, the case shows payment progress: payments recorded on the case since approval, less reversals, against the agreed amount (waiting, open, paid in full, or expired). A supervisor closes an approved offer when it is paid, expired or no longer wanted, so another can be made.
- New screens: "Settlement offers" panel on the case, and a "Settlement offers" list for supervisors (all waiting offers, oldest first).
- New table `debtcollection_settlement_offers` (migration V1196). Nothing changes for anyone until an offer is made.

**Known limits**
- **Tracking only.** Approval does not reduce the case balance, post anything, write anything off, or change the case status. When the agreed amount is paid, the discount still has to be written off (through the write-off request) and the case closed by hand.
- Payments are counted by the time they were recorded (on or after approval), not by whether they were meant for this offer. Payments recorded before approval do not count.
- No entry is added to the case history, and the debtor is not told anything.
- Whether a "full and final" discount is allowed, and on what terms, is a business and legal matter; this records the agreement, it does not make it binding.

**Checked**
- `SettlementRulesTest`: 12 pass. Syntax check of the three Java files.
- Migration V1196 on a scratch Postgres: runs twice without error; a second waiting/approved offer on the same case is refused; an offer at or above the balance is refused; the payment-since-approval query returned 300 for 400 paid, 100 reversed and one payment before approval.
- vitest for the debt collection folder: 243 pass (new: logic 12, panel 10, supervisor list 5); `tsc` reports nothing in the touched files.

**Not run**
- Maven compile, Spring start, the endpoints (including the separation-of-duties call and the row locking), and a browser check. The service itself was not run against Postgres; only its SQL was.

## Patch 0567: refund an overpayment to the debtor, with a second approver (Collections Agency)

**What changed**
- When a debtor has paid more than they owed, the trust ledger tab now offers **Refund** next to each overpaid account (managers and administrators). A refund request has an amount, up to the overpaid amount and up to what is held in trust for the client, and a reason of at least 5 characters. One waiting request per debtor account.
- An administrator approves or declines. **A different person must approve**, and the approver records the **bank payment reference**. The person who asked can approve their own only if "allow self-approval" is on in the trust settings (it is OFF by default), and then must give a reason, which is kept. The requester can withdraw a waiting request. On approval the amount and the overpaid amount are checked again, because either can change after the request.
- Approval writes a new **REFUND** row to the trust ledger (new migration V1197 widens the allowed row types), lowers the debtor's overpaid amount and the client's trust balance. The trust reconciliation now subtracts refunds, so it still balances, and shows the refunds total. The client statement shows the refund line, "Refunded to a debtor who overpaid", with its own total (`refundedToDebtors`); its closing balance already reflected it.
- A receipt cannot be reversed once any refund has been made to that debtor (the message says to record the correction separately).
- The ledger list labels reversals and refunds correctly (it showed both as "Remittance").
- Nothing changes until someone asks for a refund.

**Known limits**
- **Records the payout; does not move money.** The bank payment is made outside, and nothing is posted to the general ledger (the trust ledger stays this module's own record).
- Commission is not touched: the refund comes out of the client's trust balance, and commission on a later remittance is worked out on what is then held. The decision to charge no commission on an overpaid excess is therefore only fully true if the refund is made before the remittance; an excess remitted before a refund is not clawed back here.
- Managers cannot see waiting requests (the list is for administrators); after sending they only see a confirmation.
- The refund is by amount, not tied to a particular receipt. Part of a refund is not tracked back to which payment caused the overpayment.
- No notice goes to the debtor or the client.

**Checked**
- `CollAgencyRefundRulesTest` 12 pass; trust rules test 5 pass (new: refunds off the expected balance); statement rules test 6 pass (new: refund line and total). Syntax check of all changed Java.
- Migration V1197 on a scratch Postgres (with the earlier constraint migration): runs twice; a REFUND row without a debtor account is refused; a second waiting request for the same debtor is refused; a zero amount is refused.
- vitest for the agency folder: 128 pass (new: logic 8, panel 8); `tsc` reports nothing in the touched files.

**Not run**
- Maven compile, Spring start, the endpoints, the refund service against a database (the approve path writes through JPA and JDBC in one transaction and has not been run), and a browser check. Existing code that reads trust ledger rows by type was searched; the statement and reconciliation were updated, and the bank matching and work-list queries only read RECEIPT rows.

## Patch 0568: tiers and limits for the agency, off by default (Collections Agency)

**What changed**
- The agency can now have a tier from the shared module tier book, with limits on **active creditor clients**, **active collectors** and **open debtor accounts**, and an optional price for each extra. Each limit can be empty (no limit).
- **Nothing is shipped: no tier, price or limit is seeded**, because the plan figures for this module are not in the project. A platform administrator defines tiers and limits through new administrator endpoints (`PUT /api/v1/admin/collections-agency/tiers/{code}` and `.../tiers/{code}/limits/{key}`); assigning a tier to a business and pricing it use the existing module tier endpoints. A business with no tier has no limits, exactly as today.
- Enforcement is per business and **OFF** by default. MONITOR only writes a line to the server log. ENFORCE refuses adding or reactivating a creditor client, or a collector, past the limit, with a message that says what the limit is and that nothing existing has been touched. Open debtor accounts are counted and shown but never refused, because refusing would stop a placement or import half-way.
- Agency users with Collections Agency access see "Your plan" at the foot of the Profile tab (only when a tier is assigned): usage against each limit, the warning at 80% and 100%, what extras would cost, and the plan price marked "not yet approved" when it is.
- New tables `collagency_tier_limits` and `collagency_entitlement_settings` (migration V1198).

**Known limits**
- Because nothing is seeded, this does nothing until an administrator creates a tier, sets limits, assigns it and (to refuse anything) switches enforcement on.
- No billing: prices and extras are shown, never invoiced; overage billing is not built.
- No audit-trail entry when the mode is changed or a limit is passed (the module is not allowed to depend on the audit trail); both are written to the server log only.
- Collector users are not refused through the shared sign-in/user hook, only when a collector record is created or reactivated. Feature gating by tier (which screens a tier unlocks) is not built.
- Counts "active collectors" as collector records marked active, not people with Collections Agency permissions.

**Checked**
- `CollAgencyEntitlementRulesTest`: 7 pass. Syntax check of the five changed or new Java files.
- Migration V1198 on a scratch Postgres (with stand-ins for the shared tier tables): runs twice; an unknown tier and an unknown limit key are refused; the three usage counts, the current-tier lookup and the limit upsert gave the expected results on seeded rows.
- vitest for the agency folder: 132 pass (new: logic 2, card 2); `tsc` reports nothing in the touched files.

**Not run**
- Maven compile, Spring start, the endpoints, the hook inside client and collector creation (added as an optional field, so the services' constructors are unchanged), and a browser check.

## Patch 0569: strategies for the agency, as suggestions (Collections Agency)

**What changed**
- A new **Strategies** screen. An administrator writes strategies: a balance band and a days-since-placement band, an order, a wait-after-contact period (0 to 30 days), and up to 12 steps by day (call, send a reminder, send a formal demand, report to the creditor client, review for return to the client, other), each with an optional instruction. A strategy can be switched off.
- For each open account the first matching strategy (lowest order number, then name) gives the **next step**: the latest step whose day has come and that has not been handled. Earlier unhandled steps are passed over, so an account that joins late does not get a pile of steps. Collectors see these under "Next steps" (optionally only their own accounts) and press **Done**, which records who and when. Done on a step that is no longer the next one is refused with a message.
- An account is **left alone** while a dispute is open, while a promise to pay is still open (a broken promise does not hold a step back), or if the debtor was contacted within the strategy's wait period. Terminal accounts and accounts with no balance are not listed.
- Editing a strategy keeps a step on the same day as the same step, so what was already done on accounts still counts; steps on days no longer listed are removed.
- New tables `collagency_strategies`, `collagency_strategy_steps`, `collagency_strategy_done` (migration V1199). **No strategy is shipped**, so nothing is suggested until one is written.

**Known limits**
- **Suggestions only.** Nothing is sent to a debtor, no task is created, and no account or contact log is changed; "Done" only records that the step was done. Doing the step (the call, the letter) is still logged by hand in the contact log.
- Days are counted from the **placement date**, not the original due date, because the agency does not reliably hold the latter. The same strategy therefore ages accounts from when they came to the agency.
- No scheduler and no notifications; the list is worked out when the screen is opened (first 500 accounts).
- Risk, collector workload and the creditor client are not criteria.
- A step is not tied to a contact log entry; a collector can press Done without logging a contact.
- Changing a strategy's bands changes which accounts it applies to straight away; steps already marked done on an account stay done even if a different strategy later applies (done is recorded per step, so a different strategy's steps start fresh).

**Checked**
- `CollAgencyStrategyRulesTest`: 8 pass (validation, bands, order, skip reasons including broken and open promises, latest step suggested and earlier passed over, title). Syntax check of the changed Java.
- Migration V1199 on a scratch Postgres: runs twice; two steps on the same day and an unknown action are refused; a step on the same day keeps its id and its done record; deleting a strategy removes its steps; recording done twice keeps one row.
- vitest for the agency folder: 149 pass (new: logic 8, screen 9); `tsc` reports nothing in the touched files.

**Not run**
- Maven compile, Spring start, the endpoints. The suggestion and mark-done queries reuse the My work account query with a null collector parameter and one extra account filter; that null parameter has only been tested as a literal NULL, not through JDBC. A browser check.

## Patch 0570: team scope for cases (Debt Collection)

**What changed**
- New **Teams** screen (Setup). An administrator creates teams (name unique per business, ignoring capitals), switches them off and on, and ticks which registered collectors are on each team.
- A case can be put on a team (administrators, "Team" field on the case) or taken off every team. The change is recorded in the case history. A case with no team is visible to everyone with Debt Collection access, as today.
- New permission **DEBTCOLLECTION_ALL_TEAMS** ("See every collection case"). Migration V1200 gives it to every role that holds any Debt Collection permission, so **nobody sees less on day one**. Take it off a role and its people see: cases with no team, cases of a team they are on (the team must be switched on), and cases assigned to them.
- For people without it, the case list, the case count, the register export and every `/cases/{id}/...` address are limited this way; an address for a case outside their view is refused with a message saying to ask for team membership or assignment.
- The case response now carries `teamId`. New tables `debtcollection_teams`, `debtcollection_team_members`; new column `debtcollection_cases.team_id` (all in V1200, re-runnable).

**Known limits**
- **Not a security boundary yet.** Only the case list, count, export and the `/cases/{id}/...` addresses are scoped. Not scoped: records addressed by their own id (write-off requests, settlement offers, payment plans, promises, disputes), My Work, the pending lists, the dashboard totals, aging and recovery reports, the overdue-no-case list and notifications. A person outside a team can still see totals and some records that include those cases.
- Switching a team off hides its cases from its members (they see them only if assigned). Cases stay on the switched-off team until moved.
- Members are chosen from registered collectors, so someone who is not a collector cannot be put on a team.
- Role templates were not updated: new businesses created from a template will not get the new permission until it is added there. Existing roles are covered by the migration.
- The permission is not shown to the role editor in any special way; it is a normal permission to grant or remove.
- No bulk "move these cases to a team" action.

**Checked**
- `CaseScopeRulesTest`: 9 pass (see-all, no team, own team, other team, assigned to me, no user, case id in addresses including `/count` and other trees, team name). Syntax check of the changed Java (the two configuration `@Override` messages are the missing Spring stubs of the local checker).
- Migration V1200 on a scratch Postgres: runs twice; the permission is granted only to the role that held a Debt Collection permission; duplicate team name in different capitals refused.
- vitest for the debtcollection folder: 255 pass (new: logic 4, screens 8); `tsc` reports nothing in the touched files.

**Not run**
- Maven compile, Spring start, the endpoints, the interceptor. The scoped JPQL queries (`findAllActiveScoped`, `countScoped`, with the `IN` list and a placeholder id when the person is on no team) have not been run against Hibernate. The new `teamId` on the case response changes the constructor; no other caller was found by search.
- No browser check of the Teams screen or the case field.

## Patch 0571: team scope also covers records of a case (Debt Collection)

**What changed**
- For people without "See every collection case", addresses for a record of a case by its own id are now refused when the case is on a team they are not in: settlement offers, write-off requests, promises to pay, disputes, legal handovers, legal notices, communications, payment plans and work items (for example `/write-off-requests/{id}/approve`). Records of unknown ids still give a 404.
- The webhook receiver and webhook admin addresses are left out.

**Known limits**
- Still not scoped: the pending lists (write-offs, settlement offers), My Work, the dashboard totals, aging and recovery reports, the overdue-no-case list, suspense, and notifications. The pending lists are administrator screens, and administrators normally keep "see every case".
- Still not a security boundary until those are done.

**Checked**
- `CaseScopeRulesTest`: 10 pass (new: record addresses traced to a case; `/pending`, teams, webhooks and cases are not matched as records).

**Not run**
- Maven compile, Spring start, the interceptor. The table names in the fixed list were read from the migrations; each has `tenant_id`, `case_id` and `id`, but the query was not run against every table.
