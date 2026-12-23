# Insurance Brokerage changelog

## 0936 — Documentation set (docs only, no code, no migration)

- New `IB_00_INDEX.md` to `IB_14_GLOSSARY.md` and generated `reference/` (160 endpoints in 28 controllers, 41 tables, class map): overview, architecture, data and privacy, access model, lifecycle, commission and money, client link and documents, configuration, admin and user guides, runbook, testing, decisions and limits, glossary.
- Every `insbrok_*` table and `InsBrok*` class named in the new documents was checked to exist in the migrations or source.
- Not run: anything. Nothing executable changed. The documents describe the code and changelog as read; they have not been checked against a running system. `BROKERAGE_STATUS.md` remains a historical audit (see `IB_13`).

## 0934 — Cancelling a policy can raise credit notes (V1478)

A company setting, **off by default**, makes cancelling a policy credit what is still owing on its commission invoices.

- **Owner choices.** A company setting (admin only, on the Settings screen); when on, cancel credits the whole open balance of each sent or part-paid commission invoice of that policy. Same rights as cancelling (manage or admin), which are the rights of a manual credit note.
- **How.** Each credit goes through the same `issueCreditNote` as a hand-raised one (reason "Policy cancelled", reversing ledger entry as 0912). Draft and fully paid invoices are skipped; money already paid is never touched. If any credit fails the whole cancel is rolled back.
- **History.** The cancel entry gets "(N credit note(s) raised)", a count only. The setting change is recorded as a before/after.
- **Screens.** A checkbox on the settings screen; the cancel dialog says which of the two behaviours applies.
- **Not undone.** Reinstating a policy does not cancel a credit note.
- **Data.** V1478 adds `insbrok_settings.credit_on_cancel` (default false); safe to run twice.
- **Not run here.** Maven, a browser, a live cancel with a real ledger posting.

## 0932 — Adviser splits start on a date (V1477)

A policy's adviser split (0924) now starts on a date. Each income line uses the split in force on that line's own date, so changing a split from today no longer restates earlier months.

- **Owner choices.** The date of the income line decides (commission: statement date; client commission paid: day recorded; fees: charged date, or paid date for paid fees; clawback: day recorded; expected commission: term start). Splits made before this apply from the beginning (2000-01-01). A change takes a start date, and an admin may use a past date; that restates reports from that date and is recorded in the history.
- **Changing.** Admin only. Saving replaces only the version that starts on that exact date. An empty list means "not split from this date" (back to the client's adviser). Admins can also remove one version by its date. The default date is today. To replace an old split everywhere, use 2000-01-01.
- **Where it applies.** The by-adviser income report and the adviser statement (both use the same dated rule). Totals never change. A renewal keeps all versions.
- **History.** Records percents, the number of advisers and the date only, never names or ids.
- **Data.** V1477 adds `effective_from` (default 2000-01-01), allows an "ended" marker row (no adviser, no percent), and widens the unique key to include the date.
- **Not run here.** Maven, a browser, a live request. The income query (with the new date column) and the table changes were run on a scratch database; the query returned no rows because nothing was seeded.

## 0930 — Fees on the client link (V1476)

A client link can also show the client's fees, when staff choose it for that link.

- **Per link, off by default.** A "Show fees" tick when making a link (column `insbrok_client_links.show_fees`, default false, V1476). Links made before this stay as they were. The staff list shows a "Fees shown" tag.
- **What the client sees.** Fee type, amount, date, reference, and charged, paid (with date) or waived, plus the total charged and not yet paid. Never the internal note, the waive reason, who recorded it or the policy. A reference that looks like an identity number is left out.
- **Still record only.** Fees raise no invoice and post nothing to the ledger; the page only shows what staff recorded.
- **Not run here.** Maven, a browser, a live request. The fees query was checked on a scratch database for syntax and columns only.

## 0927 — Policy documents, shareable with the client (V1475)

Files can be kept against a policy, and shared with the client's private link (0926).

- **Staff.** A "Files" panel on a bound policy: add (types Schedule, Certificate, Invoice, Endorsement, Valuation, Other; 15 MB; the same file-signature check as the insurance module; the file goes to the shared file storage), download, remove, and share or stop sharing. Reading needs read, manage or admin; changing needs manage or admin. Everything checks the caller may see the policy's client.
- **Private by default.** A new file is never shared; sharing is a separate, undoable step. Added, shared, un-shared and removed are in the client's change history by document type only, never the file name.
- **File names.** A name holding 13 digits in a row is refused (it is shown to the client and kept in storage). Paths and control characters are stripped.
- **Client.** The link page lists shared files of the client's own non-quote policies and downloads them through `/api/public/brokerage-client/{token}/documents/{id}`: re-checks the link each time, attachment only, `nosniff`, `no-store`, rate limited with the page. Storage keys and uploader names are never sent.
- **Not run here.** Maven, real file storage, a real upload or download, a browser. The table was checked on a scratch database (applied twice, type check refuses a bad value).

## 0926 — Client link (read-only)

A client can be given a private link to a read-only page of their own policies and their own commission invoices. No client accounts or passwords.

- **How it works.** Staff with manage or admin rights make a link for one client (7, 30 or 90 days), from the client screen ("Client link"). The address is shown once; only its SHA-256 is kept (table `insbrok_client_links`, V1474). A link can be switched off, expires on its own, and stops working if the client is made inactive. Every call re-checks the link.
- **Public path.** `/api/public/brokerage-client/{token}` (web page `/brokerage-client/:token`). Added to the public list in `SecurityConfig` and rate limited in `RateLimitFilter` (also 60 a minute per address inside the service); pinned in `PublicPathsPinnedTest`. Answers carry `no-store`. A wrong, expired, switched-off or inactive-client link all answer "not available".
- **What the client sees.** Policies (not quotes): number, insurer, cover, asset type and reference, term, status, premium, sum insured, excess. Invoices (not drafts): number, dates, total, paid, credited, balance. Nothing else: no commission rate, adviser, notes, cancellation reason, contact details, identity numbers, fees, ledger detail or splits.
- **Look only.** The page has no write endpoint, no upload and no payment.
- **History.** Making and switching off a link is recorded against the client (no secret, no address). The staff list shows state, expiry and how often it was opened.
- **Not built.** Policy documents came in 0927. Client fees were not chosen.
- **Not run here.** Maven, the real security chain, a browser, a live request, a real policy/invoice read (queries were checked on a scratch database for syntax and columns only).

## 0925 — Adviser statement for a month (no migration)

Owner decisions (2026-12-23): each adviser can open their own statement as well as admins opening anyone's; on screen with a CSV download.
- `GET /adviser-statement?month=2026-12&adviserUserId=` (anyone with module read, manage, admin or view-all; read-only, no-store). It takes the same recorded facts as the income report for that month, shares them by the policy splits (0924), and lists one adviser's share by policy: insurer commission, commission paid by clients, fees paid, and clawbacks beside them (not taken off). It adds up recorded amounts only: no payslip, no payout, nothing posted, and no combined figure that mixes commission with clawbacks.
- Who sees what: admins and see-all holders may open any adviser's statement and see client names. Anyone else may open only their own (asking for another adviser is refused before anything is read), and their statement names policies by number and insurer but never a client, because a split can include policies of clients outside their scope. The adviser must be a user of the company; every query is company-scoped.
- Rules (`InsBrokRules`): `adviserShares` (the 0924 sharing, now keeping the policy on each fact; `adviserFacts` uses it, so the report is unchanged), `STATEMENT_KINDS`, `statementLines`, `statementTotals`, month checks (2000 to 2100). Income not tied to a policy (a client fee with no policy) gets its own line.
- Screen: a new "Adviser statement" section under Money, month picker (starts on the last complete month), an adviser picker for people who see every client, and a CSV download. The CSV reuses the HR export helper that stops a cell starting with = + - or @ from running as a formula, is named by month only (never by adviser), and carries the on-screen note.
- Tests: 16 rule and wiring tests (`InsBrokAdviserStatementTest`), 12 web tests; mutations 16/16 Java and 13/13 web. The new policy-details query ran on a scratch database (its columns resolve; it returned no rows because the seed insert was rejected, so it was not run against real rows). Not run: Maven or Spring, the screen in a browser, a real download.

## 0924 — Adviser splits on a policy (V1473)

Owner decisions (2026-12-23): set per policy; changes the by-adviser income report only; whole percents adding up to 100.
- New table `insbrok_policy_splits` (policy, adviser, whole percent 1 to 100, one row per adviser per policy). A policy with no rows is credited wholly to its client's adviser, as before.
- Rules (`InsBrokRules`): two to five advisers, each once, each a whole percent, adding up to 100. `apportion` shares an amount to the cent (HALF_UP) and gives whatever rounding leaves over, positive or negative, to the first adviser, so the shares always add up to the amount. `adviserFacts` turns each income fact on a split policy into one fact per adviser; every other fact stays with the client's adviser. The report's grand total does not change.
- Server: `GET /policies/{id}/splits` (read access, limited to policies of clients the caller may see, no-store) and `PUT /policies/{id}/splits` (admins only, like setting a client's adviser; an empty list removes it). Advisers must be users of the company. A change is written to the change history as a count and percents only, no names. A renewal term copies its predecessor's split, so renewing does not quietly move the income. The income report's facts now carry the policy they came from.
- Screen: an "Adviser split" panel on a bound policy (everyone who can open it sees who shares it; admins get Change, with Add adviser, Share evenly and a running total).
- Nothing is posted, nobody is paid, no invoice or expected commission changes. There is no effective date: the split in force today is used for every date in a report, so changing it changes past reports (the screen says so).
- Tests: 22 rule and wiring tests (`InsBrokSplitTest`), 1 existing wiring test updated for the new fact shape, 17 web tests; mutations 17/17 Java after tightening two tests that first missed (history message, delete company filter), 9/10 web (the survivor is equivalent: a blank percent cannot reach the request). V1473 applied three times on a scratch database; the changed income query was rebuilt from the Java source and run there, and the split queries and constraints (duplicate adviser, percent 0) were checked. Not run: Maven or Spring, the Java mapping of the new column, the screen in a browser.

## 0919 — Clawbacks on cancelled policies (no migration)

Owner decision (2026-12-23): allow clawbacks on cancelled rows and keep them void.
- Cancelling a policy still marks its expected commission void, and the expected totals and the income report's expected column are unchanged. What changed: a void row whose policy was cancelled now takes a clawback (up to the amount that was expected, as before) and the 0918 suggestion, and shows the "Taken back" button. This includes policies cancelled before this patch. A row void for any other reason still takes none.
- Server: one rule, `InsBrokRules.clawbackAllowed(expectedStatus, policyStatus)`, used by recording and by the suggestion, both limited to the company. The screen uses the same rule to show the button.
- Clawbacks already counted in the income report (every active one) are unaffected; the difference column still shows a dash for a void row.
- Tests: 2 rule and wiring tests added, 1 web test; mutations 9/9 (after tightening a wiring test that first missed a company filter). Not run: Maven or Spring tests, a browser.

## 0918 — Suggested clawback from the days left in the term (no migration)

Owner decision (2026-12-23): the unexpired share of the term, by days. The rule is yours, not any insurer's: check each suggestion against the insurer's own terms.
- `GET /expected-commissions/{id}/clawback-proposal?asOf=` (manage or admin; reads only, no-store). Suggested amount = commission expected x days left after the date / days in the term, to the cent (half up), never more than what is still expected after earlier clawbacks. Before the term starts the whole term is left; on or after the end, nothing. No term dates, or a term with no length, gives no suggestion and says why.
- The "Taken back" dialog has a date ("Cancelled or lapsed on", today by default) and a "Suggest from days left" button. It fills the amount and a reason like "Pro rata: 100 of 365 days of the term left" and shows how it was worked out. Staff change it or record it as before; nothing is recorded, posted or sent by the suggestion, and the existing clawback checks still apply.
- Worth knowing: cancelling a policy marks its expected commission void, and a void row took no clawback (0839); 0919 now allows it for cancelled policies.
- Tests: 9 rule and wiring tests; 3 web tests; mutations 11 of 13 caught, the other two being a harmless clean-up of a negative remainder and a length cut that cannot happen. Not run: Maven or Spring tests, a browser.

## 0916 — Income report by branch (no migration)

The Income report gets a "By branch" grouping beside insurer, client and adviser. Each recorded amount goes under the branch of its client; a client with no branch, and statement lines not yet matched to a policy, go under "No branch set". It only groups what is already recorded, so the branch rows add up to the same totals; no profit figure, nothing posted. Same limit as the rest of the report: admins and people who can see every client only (the service checks first). Branch names are the company's own, read for this company only. Adviser-scope or branch-scope users still cannot open the report.
- Tests: 5 rule and wiring tests, 1 web test; mutations 7/7. Not run: Maven or Spring tests, a browser.

## 0915 — Ready-filled credit note on the review flag (no migration, screen only)

On the Commission screen, an invoice flagged "Policy cancelled" or "Policy lapsed: review this invoice" now has a "Credit this invoice" button. It opens the credit note dialog with the whole balance still owing and the reason "Policy cancelled" or "Policy lapsed" filled in. Staff can change both or close it; nothing is issued, posted or sent until they press "Issue credit note". No server change: the same checks as 0912 apply, and a pro rata amount is still for staff to work out.
- Tests: 3 new web tests; mutations 6/6. Not run: a browser.

## 0912 — Credit notes on commission invoices (V1471)

Owner decisions (2026-12-23): partial or full credit with a reversing ledger entry; only what is still owing can be credited.

- New table `insbrok_commission_credit_notes` and a column `credited_amount` on the invoice. A credit note can never be changed or deleted (database lock, error 23514); a reason of at least 5 characters is required. Numbers run per company: IB-CN-00001, IB-CN-00002 and so on.
- `POST /commission-invoices/{id}/credit-notes` (manage or admin) and `GET` the same path (read). The amount includes VAT, is in rands and cents, and cannot exceed what is still owing (total less payments less earlier credits). A draft invoice cannot be credited. Reasons refuse 13 digits in a row.
- The VAT part is the invoice's own VAT share of the credit, to the cent; the last credit takes whatever VAT is left, so credits together never leave a cent over or short. No tax rate is held in code or set here.
- The ledger entry is the reverse of the invoice's entry: debit revenue (4000) and VAT output (2100), credit receivable (1100). It is posted once through the accounting facade with its own key. If an account is missing, or posting fails, the failure is recorded for the accountant and the credit note still stands, as for payments. A company with the accounting seam switched off posts nothing.
- Status: an invoice with nothing left owing is PAID if anything was paid, otherwise CREDITED. A payment after a credit closes it the same way. Money already received is never refunded here: refunds stay with your accountant.
- Commission screen: a "Credit note" button next to "Record payment", a dialog with the amount, a reason and earlier credit notes, and a "Credited" line under the paid figure.
- Not changed: the invoice itself, its original entry, expected commission, clawbacks and the income report. Cancelling a policy still does not raise a credit note by itself; staff issue it, after the "review this invoice" flag. Pro rata formulas are not built.
- Tests: 19 rule, entity and wiring tests (run here with the entity's annotations stripped, because Hibernate jars are missing); 4 web logic tests and a wiring test. Mutations 20/20. V1471 applied twice on a scratch database and its constraints and lock exercised.
- Not run: Maven or Spring tests, the service against a real database, posting to a real ledger, a real browser.

## 0865 — Statement lines from a CSV file

No migration. Records only: nothing is posted, and no line is matched automatically.

- On an open statement, **Add lines from a CSV file** reads the file in the browser (commas, semicolons or tabs; quoted cells; amounts like "1 234,50", "R1,234.50", "(120.00)" or "-120" for a charge back). Staff choose which column is the policy number, description and amount, with a first guess from the headings, and see the lines before anything is sent.
- Rows with no usable amount, a zero amount, or text over the limits are **left out and listed with their row number**. Lines whose policy matches nothing are still added, unmatched, for a person to resolve as with typed lines.
- The server takes at most 500 lines at a time, checks every line first, and adds all of them or none (the message names the line that is wrong). Needs manage or admin access, an open statement, and is refused for people limited by adviser access, like the other statement actions.
- The change history records "N lines added from a file", never the lines. The file itself is not stored.

## 0864 — Smaller gaps: leads and history follow branch access, history buttons, more cover types

No migration. Owner-approved behaviour changes are the first two items, and they only matter when adviser or branch access is switched on.

- **Leads follow branch access.** A lead belongs to its owner, so branch access now means the lead's owner is in the person's branch, in addition to the existing adviser rule (the owner is the person). A lead with no owner is hidden from a limited person. Admins and see-all holders are unaffected.
- **Change history follows adviser and branch access.** For a limited person: the history of a client, policy, commission invoice or lead is shown only when they can see that client or lead (otherwise "not found"); the all-changes list shows only those four kinds, for records they can see. Setup and other history (insurers, products, settings, representatives and so on) is for admins and see-all holders, and asking for it by record gives an access refusal. Nothing changes for people who are not limited.
- **History buttons** on the client and insurer lists.
- **Home and Commercial asset** added to the cover lists on the policy, client and agreement screens. These codes were already accepted by the server and the quote screens.

## 0863 — Income report (no migration)

- New "Income" section: sums of what has been recorded over a date range you choose (default: 1 January to today), grouped by insurer, client or adviser, with a total line.
- Columns: commission the insurer paid (statement lines matched to a policy, less charge-back lines, by statement date); commission paid by clients on commission invoices (by the day recorded); fees charged, paid and waived; clawbacks still in force; and expected commission for terms starting in the range beside what has been matched to those records. Statement lines not yet matched to a policy are shown under "No client".
- Income only, as chosen by the owner. No costs are recorded anywhere in this module, so there is no profit or margin figure, nothing is posted, and it is not a ledger. Clawbacks sit beside commission and are not taken off it. Nothing is calculated from a rate.
- Only admins and people who hold INSURANCEBROKERAGE_VIEW_ALL can open it, whatever the adviser and branch switches are set to. A person with only the read, manage or branch-limited access gets a refusal, and the menu entry is hidden from them.
- One read-only server endpoint; it writes nothing and records no history. Ranges over ten years are refused.
- Checks: 101 rule and 97 wiring tests; 27 of 27 server breakages caught (one assertion tightened); web 211 tests in the brokerage folder (10 new), 20 of 20 web breakages caught (after tightening three); the nine summing queries run together on a scratch database with in-range, out-of-range, withdrawn, unmatched, waived and charge-back rows, and the figures checked by hand; tsc 38 (unchanged). Maven and Spring were not run here.

## 0859 — Needs and advice records (V1394)

- New "Needs and advice" block on the client page (Find a client). Staff record what was discussed with a client (needs analysis: date, needs discussed, cover considered) and the advice given (date, summary, the client's decision: Accepted, Declined or Put off for now). A policy can be linked. The person recording is the signed-in person.
- A record only. Nothing is rated, suggested or checked, no product is picked for anyone, and no standard or legal compliance is claimed.
- A saved record is never changed or removed. A correction is a new entry of the same kind that points at the original, with a note saying what it corrects; the original stays visible and shows "Corrected once". The database itself refuses UPDATE and DELETE on the table, so this holds even outside the application.
- Because of that, removing a tenant's data later would have to disable the guard on purpose; it is not done by any screen.
- Text refuses 13 digits in a row (identity-number shape). The change history keeps only that a record or a correction was added, never any text. Adviser and branch access apply through the client. Managers add; anyone with a brokerage role can read.
- Checks: 91 rule and 96 wiring tests; 27 of 27 server breakages caught (one assertion tightened); 12 new web tests, 25 of 25 web breakages caught; V1394 run twice on a scratch database and the freeze trigger, kind and decision checks and the correction link checked as SQL; tsc 38 (unchanged). Maven and Spring were not run here.

## 0858 — Client 360 page and client search (no migration)

- New "Find a client" section: type at least two letters of a client or contact name and open a one-page summary of that client. Only clients the person's adviser and branch access allows are searchable and openable; one they cannot see is "not found".
- The page shows the latest ten policies, quote requests, claims, complaints and fees as already recorded, then the stage, segments and contact notes, the onboarding checklist, the people around the client, and the change history. It adds up, scores and calculates nothing: the one line at the top only counts the rows shown that are not finished, and says "latest" because only ten of each are shown.
- Quick actions, as chosen by the owner: Request quotes and Record a fee open the same forms the other screens use, already set to this client. Contact notes are added in the notes block on the page. Policies, claims and complaints are changed on their own screens.
- One new read-only server endpoint (`GET /clients/{id}/overview`); it writes nothing, records no history and needs only a read role. The other blocks reuse the existing endpoints, so every existing rule and limit still applies.
- Checks: 96 wiring tests (one new covering access-first, read-only and the controller); 12 of 12 server breakages caught; web 189 tests in the brokerage folder (9 new), 17 of 18 web breakages caught (the other changes nothing); the six summary queries run on a scratch database; tsc 38 (unchanged). Maven and Spring were not run here.

## 0857 — Product list and quotes (V1393)

- New "Quotes" section. Staff keep a product list per insurer (name, type of cover, note; nothing is priced), raise a quote request for a client (type of cover and what is to be insured), type in each quote an insurer sends, and compare them side by side.
- Figures are typed by staff: premium, how often it is paid, excess, sum insured, date received, valid-until date, and notes on limits, exclusions, conditions and benefits. Nothing is fetched from insurers or checked against them.
- Fixed steps: Requested, Submitted to insurer, Quotes received, Presented to client, Accepted, Declined, Expired. Moves go forward one step; Declined (with a reason) and Expired can happen from any open step. Quotes can be added or edited only while submitted or received, and Quotes received and Presented need at least one quote.
- Chosen by the owner, not the default: the comparison marks the lowest premium. It is shown only among quotes paid at the same frequency, with the caption that a lower premium is not automatically better. It is a display only and changes nothing.
- Chosen by the owner, not the default: accepting a quote creates a policy in quote status from it. The accepted quote must belong to the request and still be valid. Nothing is bound, activated, invoiced or posted.
- "Save this comparison" keeps a frozen, numbered copy of the quotes; moving to Presented keeps one automatically and marks it as shown to the client. A saved copy never changes if a quote is edited later.
- Notes refuse 13 digits in a row (identity-number shape). The change history, on the client, records only that a request, quote, move or product change happened, never figures or notes. Quote requests follow the same adviser and branch access as the client.
- Checks: 85 rule and 98 wiring tests; 36 server breakages caught (one assertion added); web 18 new tests, 32 web breakages caught; V1393 run twice on a scratch database and the snapshot insert, the once-only guarded move and the keep-the-product-on-edit update checked as SQL; tsc 38 (unchanged). Maven and Spring were not run here.

## 0856 — Representatives and training record (V1392)

- New "Representatives" section: a record of the people who act for the brokerage (name, optional linked user, role, a licence or registration reference typed by staff, start and optional end date) and of the training each one logs (activity, provider, date, hours).
- A record only. Nothing is checked against any regulator, no standard is named, there are no targets or pass marks, and no reminders or emails are sent. The reference is kept exactly as typed.
- Status: Active, Suspended (can be reinstated) or Ended. Ending needs an end date (not before the start, not in the future) and is final: an ended representative cannot be edited, reinstated or given more training.
- Training entries are add-only. A wrong one is voided with a reason; it stays on the list and is left out of the hours. The list shows each person's hours for this calendar year.
- End dates that have passed, or fall within the company's window (default 60 days, 14 to 365), are marked on the list. An admin sets the window and may set a yearly hours figure, which is shown beside each person's total as a note only, never a target.
- Names, roles, references, activities, providers and reasons refuse 13 digits in a row (identity-number shape). The change history keeps only that something was added, edited, ended, or voided, never a name, reference, activity or reason.
- Not tied to clients, so adviser and branch access do not apply. Managers add and change; anyone with a brokerage role can read; only admins change the settings.
- Checks: 78 rule and 89 wiring tests, 29 breakages caught (one assertion tightened); web 162 tests, 22 web breakages caught; V1392 run twice on a scratch database and the yearly-hours total, ended-once guard and void guard checked as SQL; tsc 38 (unchanged). Maven and Spring were not run here.

## 0855 — Branches and the see-all permission (V1391)

- New permission INSURANCEBROKERAGE_VIEW_ALL: lets a manager see every client while adviser or branch access is on, without being a full admin. No role is given it by this patch; an owner grants it by role. A role needs a fresh sign-in after it is granted.
- Branches: names are the company's own, added by an admin under "Stages and segments" (kind "Branch"); nothing is pre-filled. Each client and each person can be in one branch. New "Branches" button on the Clients tab (admins only) to switch branch access on or off and to set each person's and each client's branch.
- Branch access is off by default, so nothing changes until an admin turns it on. With it on, people who are not admins and do not hold VIEW_ALL see only the clients in their own branch, and the policies, commission invoices, expected commission, claims, endorsements, complaints, fees and renewals that belong to those clients. A person with no branch sees no clients. Clients in no branch are visible to admins and see-all holders only.
- If adviser access is also on, both limits apply together: your own clients, within your branch.
- Insurer statements (which cover every client) are for admins and see-all holders while either switch is on.
- Leads stay with the person who owns them and are not limited by branch.
- Admin and see-all holders now see everything under adviser access too (before, only admins did).
- The change history records that a branch or the switch changed, never the branch name.
- Under the hood every list now asks one shared place for the person's limits (InsBrokAccessService.scope / clientScope) instead of each screen doing its own adviser check.
- Checks: 71 rule and 86 wiring tests, 21 breakages caught (three assertions tightened after getting through); web 148 tests, 6 non-equivalent web breakages caught; V1391 run twice on a scratch database and the adviser, branch, both, and no-branch conditions checked as SQL; tsc 38 (unchanged). The new JPQL queries (flag-and-placeholder form) were NOT run: Maven and Spring were not run here.

## 0854 — Client fees record (V1390)

- New "Client fees" section under Money: a record of fees the brokerage charges clients (fee type, amount, date charged, optional reference, note and policy). It is a record only: no invoice is raised, nothing is posted to the ledger and commission is not affected.
- Fee type names are the company's own, added by an admin next to stages and segments (kind "Fee type"). Nothing is pre-filled and the system supplies no price or default amount: staff type each amount.
- A fee needs a client; the policy is optional and, when given, must belong to that client.
- Status: Charged, then Paid (with the date paid, not before the date charged and not in the future) or Waived (with a reason). Paid and waived are final. Only a charged fee can be edited, and only its amount, date, reference and note.
- Notes, references and reasons refuse 13 digits in a row (identity-number shape). The client's change history keeps only the amount and the new status, never the reference, note or reason.
- Adviser access applies through the client. Managers record and change fees; anyone with a brokerage role can read them.
- Checks: 68 rule and 83 wiring tests, 19 breakages caught; web 142 tests, 17 web breakages caught; V1390 run twice on a scratch database and the list, adviser and status-guard SQL checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0853 — Complaints register (V1389)

- New "Complaints" section: a register of client complaints with the date received, a subject, optional details, a handler and an outcome. It is a record only. It sets no response-time targets and makes no claim that any standard is met.
- Steps: Received, Investigating, Resolved, Closed, one step at a time and never back. Resolving needs an outcome note. Resolved and closed dates are stamped.
- The person who logs a complaint is its handler until someone else is assigned; the handler must be a user of the company, and cannot be changed once the complaint is closed.
- Details can be edited only while the complaint is just Received; a Closed complaint is final.
- The list shows how many days a complaint has been open, or how long it took once closed. Dates only; no deadlines, no overdue flags.
- Complaints and notes refuse 13 digits in a row (identity-number shape). The change history on the client keeps the new status only, never the subject, details or note.
- Adviser access applies through the client.
- Checks: 63 rule and 78 wiring tests, 21 breakages caught (two tightened after getting through); web 130 tests, 14 web breakages caught; V1389 run twice on a scratch database and the list, adviser and status-guard SQL checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0852 — Claims assistance log (V1388)

- New "Claims" section: a log of claims the brokerage helps clients with. The brokerage does not decide a claim; the log records what was reported and what the insurer said.
- Steps: Reported, Sent to insurer, In assessment, Settled, Rejected, Closed. Steps only go forward. Settled needs the amount settled; Rejected needs a note; closing a claim that was never settled or rejected (withdrawn) needs a note. An insurer claim reference can be added at any step.
- A claim can be edited only while it is just Reported; a Closed claim is final. A claim can be logged against any policy that is not a quote.
- Amounts (claimed, settled) are notes only: no ledger entry, no payment, no effect on commission or expected commission, and no change to the policy.
- Descriptions and notes refuse 13 digits in a row (identity-number shape). The change history on the policy keeps the new status only, never the description, note, reference or amounts.
- Adviser access applies through the policy's client.
- Checks: 59 rule and 77 wiring tests, 18 breakages caught; web 118 tests, 15 web breakages caught (one boundary test added after a breakage got through); V1388 run twice on a scratch database and the list, adviser, option and status-guard SQL checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0851 — Endorsements (V1387)

- New "Endorsements" section: mid-term changes to a policy kept as a record. Kinds: add an asset, remove an asset, change the cover, change details, other. Each has an effective date, a short description and an optional premium change (a note of what the insurer quoted, negative for a reduction).
- Steps: Requested, Sent to insurer, then Confirmed (needs the insurer's reference) or Declined (needs a reason). A request can be declined before it is sent. Steps only go forward. A request can be edited only while it is still Requested; Confirmed and Declined are final.
- A change can only be recorded against an active or bound policy.
- Recording or moving an endorsement changes nothing on the policy, raises no invoice, posts nothing and does not touch expected commission: staff update the policy separately.
- Descriptions and reasons refuse 13 digits in a row (identity-number shape). The change history on the policy keeps the kind and the new status, never the description, reference or reason.
- Adviser access applies through the policy's client.
- Checks: 56 rule and 74 wiring tests, 15 breakages caught; web 102 tests, 11 web breakages caught; V1387 run twice on a scratch database and the list, adviser and status-guard SQL checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0850 — Leads and pipeline (V1386)

- New "Leads" section: possible clients with name, type, contact details, where they came from, what they are interested in, an optional expected premium and a short note.
- Pipeline stage names are the company's own ("Lead stage" under "Stages and segments"); nothing is pre-filled. A lead is open, won or lost.
- Lost needs a reason. Won asks for confirmation, then creates a client from the lead's name, type and contact details only, and links the lead to it. No policy, invoice or ledger entry is created, and the lead's notes, expected premium and any identity number are not copied. A closed lead cannot be changed; add a new lead to pursue it again.
- Leads and notes refuse 13 digits in a row (identity-number shape). The change history keeps the stage name and the outcome, never the lead's name, notes or lost reason.
- Adviser access applies to the lead's owner (the person who added it).
- Checks: 53 rule and 71 wiring tests, 12 breakages caught (two tightened after getting through); web 87 tests, 11 web breakages caught; V1386 run twice on a scratch database and the list query checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0849 — Renewals work list (V1385)

- New "Renewals" section: active policies expiring within a look-ahead, plus policies that expired in the last 60 days with no outcome recorded. Soonest first, with Overdue, Due within a week, Due within 30 days and Coming up. "Only what is still open" is on by default.
- Look-ahead is a per-company setting, default 90 days, between 14 and 365; admins set it ("How far ahead").
- Staff record what happened: Renewed, Moved to another insurer, Client declined, Lapsed. Anything other than renewed needs a reason. Once per policy per expiry date, never edited. Notes holding 13 digits in a row (identity-number shape) are refused.
- Recording an outcome changes no policy, raises no invoice and posts nothing; renewing is still done on the policy. The change history keeps the outcome, never the note.
- Adviser access applies: with it on, an adviser sees only their own clients' renewals.
- Checks: 51 rule and 69 wiring tests, 11 breakages caught; web 74 tests, 13 web breakages caught (one equivalent change excluded); V1385 run twice on a scratch database and the list query checked on sample data (window, status, adviser, open-only, duplicate refused); tsc 38 (unchanged). Maven and Spring were not run here.

## 0848 — Client stages, segments and contact notes (V1384)

- Admins name the stages a client moves through and the segments clients are grouped by (button "Stages and segments" on the Clients tab). Nothing is pre-filled. Retiring a name stops it being offered; clients that carry it keep it.
- Each client has one stage (managers set or clear it) and any number of segments.
- Contact notes: date, how (call, email, WhatsApp, SMS, meeting, other), a short note and an optional follow-up date. Staff type them; nothing is read from any mailbox and no message bodies are stored. A note is only ever added, never edited; only its follow-up can be marked done. Notes cannot be dated in the future, must be at least 3 characters, and are refused if they contain 13 digits in a row (the shape of an identity number).
- The change history records the channel and the stage or segment name, never the note text.
- Stages, segments and notes never block or change a policy or invoice. Existing adviser access applies to them.
- Web: a stage and segment line and a notes list with a follow-up badge on the client screen.
- Checks: 48 rule and 66 wiring tests, 10 breakages caught; web 62 tests, 8 breakages caught; V1384 run twice on a scratch database and the profile queries checked; tsc 38 (unchanged). Maven and Spring were not run here.

## 0847 — Client onboarding checklist (V1383)

A record of what staff asked each client for and what they received. Nothing is pre-filled and nothing is blocked: it is not a statement that any legal requirement is met.

- Admins list the items the company asks for, per client type (individual or business). Items can be retired; retired items stay on clients already started.
- Starting onboarding for a client copies the active items. It is refused when no items are set up, or when it has already started. Staff can add an item for one client.
- Item steps: Requested, Received (needs a reference to where the evidence is kept, not an ID number), Verified (admins only, needs Received first), Waived (needs a reason of at least 3 characters; managers may waive). Taking a verification back is admins only. Verifier and date are stamped and cleared.
- Decisions (approve, reject, hold, reopen) are admin only and kept as an append-only list. Approving needs every required item verified or waived; the others need a reason.
- A client with an unfinished checklist can still get a policy: the screen shows a warning only.
- Every step is written to the change history (item names and statuses only).
- Web: checklist panel on the client screen, decision dialog, add-item dialog, and an admin "Onboarding checklist" setup dialog on the Clients tab.
- Checks: 45 rule and 62 wiring tests, 15 breakages caught; web 47 tests, 9 web breakages caught; V1383 run twice on a scratch database; tsc 38 (unchanged). Maven and Spring were not run here.

## 0846 — People around a client, and client groups (V1382)

First slice of plan 4.1 (Client 360), chosen by the owner on 2026-12-19.

- **People:** each client can have any number of people recorded against it: contact, director, shareholder, beneficial owner, trustee, partner, authorised representative, spouse or partner, dependant, other. Each has a name, email, phone, preferred way to be contacted, "main contact" and "may give instructions" flags, and notes. One main contact per client. A person is ended on a date, never deleted.
- **No identity numbers** are asked for or kept for these people. That is deliberate; verification evidence belongs with the onboarding work that comes next.
- **Groups:** a family, or a holding company and its subsidiaries. A client can be in several groups; a group has a role per client (principal, member, holding company, subsidiary). A group left with no clients is removed.
- Both panels are on the client screen. Everyone with a brokerage role can read; managers and admins change.
- Follows the adviser access setting (0842): with it on, a restricted person cannot open a client they do not look after, and sees only the group members they look after.
- The client's change history records "person added/changed/ended" and "group started/joined/left", with the role or type only, never names.
- V1382 adds three tables; safe to run twice.
- Not changed: the single contact fields on the client itself.
- Tests: 3 rule and 4 wiring tests added (39 rule, 57 wiring); 12 server breakages caught (one wiring test tightened after a breakage got through); web 7 added (37 in all), 4 of 5 web breakages caught first time and the fifth after a new check. V1382 run twice on a scratch Postgres, including the group and adviser-limited member queries.
- Not run: Maven or Spring tests, a browser.

## 0845 — Payments to the ledger, repeat guard, zero-premium rule (V1381)

Owner decisions (2026-12-19): post a payment to the ledger only when a bank account is chosen; refuse the same amount on the same invoice within 2 minutes; a zero-premium policy activates but raises no invoice and no ledger entry.

- **Payment form:** new optional "Paid into" bank account. With one, the payment is posted once to the ledger (money in the bank, Accounts Receivable cleared), keyed on the payment so a retry cannot post twice. A failed posting is queued in Accounting for a person, not lost. A bank account that is not linked to the ledger is refused before anything is recorded. Without one, nothing posts, as before.
- **Repeat guard:** the same amount on the same invoice within 2 minutes is refused with a message.
- **Zero premium:** activating or renewing a policy with no premium (blank or 0) creates no commission invoice, no expected commission and no ledger entry. The policy still activates, a "no invoice" line goes in its history, and the screen message says so.
- V1381 adds `bank_account_id` to payments. Payments recorded before this are not posted and nothing is back-filled.
- Not done: reversing revenue when a policy is cancelled (kept as flag-only, owner decision 2026-12-19); a way to post earlier payments after the fact.
- Tests: 1 rule test and 2 wiring tests added (36 rule, 53 wiring); 10 server breakages caught; web 3 added (30), 2 web breakages caught. The 2-minute SQL and V1381 run on a scratch Postgres.
- Not run: Maven or Spring tests, a real ledger posting, a browser.

## 0844 — Quieter, better-aimed expiry reminders (V1380)

Owner decisions (2026-12-19): admins plus the client's adviser; reminders at 30, 14 and 7 days; show the client's name; keep marking EXPIRED the day after the end date.

- A policy now gets at most three reminders (when it first comes within 30, 14 and 7 days of its end) instead of one every day for up to 30 days. A policy first noticed late gets one reminder for the stage it is in. Changing a policy's end date starts its reminders again.
- The message names the client (name only, no ID number or contact detail) and says how many days are left. Before, it showed an internal client id.
- Recipients: the same admin list as before, plus the client's adviser if there is one and they are active. The expired notice goes to the same people.
- V1380 adds `expiry_reminder_stage` and marks policies already reminded under the old rule with their current stage, so the first sweep does not send them a second round. Safe to run twice.
- Behaviour change: far fewer emails, and advisers now receive them. Adviser access (0842) is not needed for this.
- Not changed: when EXPIRED is marked; the 10:30 schedule.
- Tests: 2 rule tests and 2 wiring tests added (35 rule, 51 wiring in all); 7 breakages caught. V1380 run twice on a scratch Postgres with five test policies.
- Not run: Maven or Spring tests, a real email send.

## 0843 — Adviser access reaches commission records

Finishes the reach of the adviser switch from 0842. No migration. Nothing changes while the switch is off.

- With the switch on, expected commission, its clawbacks and the "invoices to review" list show only the clients the person looks after. A clawback on someone else's client answers "not found".
- **Insurer statements become admin-only while the switch is on**, because a statement and its matching cover every client. A non-admin who opens them gets a refusal. Turn the switch off to give them back.
- Still not limited: the change history (already manage/admin only) and insurer and agreement settings.
- Tests: 2 wiring tests added (49 in all); 6 breakages caught. The new queries were run on a scratch Postgres with two advisers.
- Not run: Maven or Spring tests, a real browser.

## 0842 — Adviser on each client, optional adviser access (V1379)

Owner decision (2026-12-19): an owner on each client, with an optional per-company switch.

- Each client has an adviser (a user of this company). A client you add is given to you. Existing clients have none until an admin sets one (new Adviser button on the Clients tab; admins only; recorded in the history).
- New setting "Limit advisers to the clients they look after" (admins, in the settings card). **Off by default, so nothing changes until it is turned on.**
- When on: admins see everything. Everyone else sees only the clients where they are the adviser, and those clients' policies and commission invoices (lists, single records, adding a quote, and the actions on them). Anything else answers "not found". Clients with no adviser are visible to admins only; the settings card shows how many there are.
- Because the module has three roles (read, manage, admin), "managers see everything" is not possible without a new permission: today **only admins see everything**. A separate "see all clients" permission would need new permission and role set-up; say if you want it.
- Not limited yet: expected commission, clawbacks, insurer statements, the invoices-to-review list and the history. Anyone with the role still sees those. Branches and finer permissions are not built.
- V1379 only adds two columns (adviser on clients; the switch, default off). Safe to run twice.
- Tests: 1 rule test and 5 wiring tests added (33 rule, 47 wiring in all); 12 server breakages caught; web 4 tests added (27), 3 web breakages caught. V1379 run twice on a scratch Postgres.
- Not run: Maven or Spring tests (including the new queries, which are only read, not run), a real browser.

## 0841 — One invoice number per company (V1378)

Owner decision (2026-12-19): one running number per company, from now on.

- New commission invoices take their number from a company-wide count (IB-CI-00001, 00002, ...) instead of a count per client, so two clients can no longer hold the same number (BRK-11).
- Migration V1378 sets each company's count to the highest IB-CI number already issued, so new numbers continue after it. It only ever raises the count, so running it twice is safe. Invoices already issued keep their numbers; duplicates that already exist stay as they are. Numbers not in the IB-CI-digits form are ignored.
- Behaviour change: numbers on new invoices jump from each client's own count to the company count.
- Tests: 1 rule test and 2 wiring tests added (32 rule, 41 wiring in all). 4 deliberate breakages caught. V1378 run twice on a scratch Postgres with two companies and a non-matching number.
- Not run: Maven or Spring tests, a real browser.

## 0840 — Change history (V1377)

Addresses BRK-13 (nothing recorded who changed what) and the policy half of BRK-05 (a policy's premium or commission rate could change after activation without a trace).

- New append-only table `insbrok_history`. Rows are only added, never changed or deleted by the code. A row is written in the same transaction as the change it describes, so they stand or fall together.
- Recorded: policy quote created, edited, bound, activated, lapsed, reinstated, cancelled (with the reason), renewed (on both terms); client and insurer created, edited, deactivated, reactivated; commission invoice issued and each payment; settings changes; agreements added and ended; clawbacks recorded and withdrawn; statements added and closed.
- A policy edit records the old and new values of insurer, cover, sum insured, premium, frequency, excess, commission rate and dates. A client or insurer edit records field names only (for example "Changed: contact email"), never the values, because they are personal.
- If no person is behind a change (a scheduled job, or a read-only support session) the actor is left empty and shown as "The system"; recording never blocks the change.
- `GET /api/v1/insurance-brokerage/history` with `entityType` and `entityId` for one record, or the latest 100 across the brokerage. Manage or admin only, because it shows what colleagues did.
- Web: a History button for managers in the policy dialog.
- Changes made before this patch are not in the history. Editing a policy after activation is still allowed and still does not touch the invoice already raised; it is now recorded.
- Not built: history on the client and insurer screens (the endpoint supports it), a brokerage-wide activity screen, filters.
- Tests: 31 rule, 39 wiring, 23 web. Not run: Maven, a browser.

## 0839 — Clawbacks and cancellation warnings (V1376)

Your decisions: staff enter the clawback amount (no formula is guessed); nothing happens automatically to the client commission invoice when a policy is cancelled, it is flagged instead; a lapsed policy's expected commission is kept and shown as at risk.

- New table `insbrok_clawbacks`: amount more than zero, reason, who and when. A clawback is withdrawn (kept on record), never deleted or edited. The total taken back cannot be more than the commission expected, and a void expected commission refuses a clawback.
- The expected-commission list now shows what was taken back and the policy status. The difference column compares what was received with what is expected after clawbacks. Statement matching uses the same net figure for "outstanding".
- When the insurer charges the amount back on a statement, a person matches that negative line to the expected commission, so the received figure falls to match.
- `GET /commission-invoices-to-review` lists invoices whose policy is cancelled or lapsed; the Commission screen flags them. The invoice itself is not changed, no credit note is raised and nothing is posted. The cancel dialog now says so.
- Lapse still changes nothing about expected commission; cancel still marks it void (0837).
- Endpoints: `GET/POST /expected-commissions/{id}/clawbacks`, `DELETE /clawbacks/{id}` (withdraw). Changing needs manage or admin.
- Not built: a formula proposal for pro rata clawback, credit notes, cancelling an unpaid client invoice, any ledger entry (BRK-04 is partly addressed: visible and recorded, not corrected in the ledger).
- Tests: 27 rule, 32 wiring, 20 web. Not run: Maven, a browser.

## 0838 — Insurer statements and matching (V1375)

Your decisions: lines typed by hand; the system suggests a match by policy number and a person confirms; records only, nothing posts to the ledger.

- New tables `insbrok_statements` (unique reference per insurer, ignoring case) and `insbrok_statement_lines` (amount never zero; a negative line is a charge back).
- A statement is open until someone closes it. Closing locks it: lines cannot be added, removed, matched or unmatched afterwards. There is no reopen. Lines left unmatched stay on record as unmatched.
- Suggestions: a line is suggested against one expected commission only when its policy number (ignoring case and spaces) points to exactly one open expected commission for that insurer, or, if several share the number, when exactly one has an outstanding amount equal to the line. Otherwise nothing is suggested. The system never matches by itself.
- A person confirms a match. The expected commission must belong to the statement's insurer and not be void. Several lines may be matched to one expected commission (part payments).
- Differences are shown, not corrected: the expected-commission table now has Received and Difference (paid more, short by, or matches).
- Endpoints under `/api/v1/insurance-brokerage/statements`: list, add, read with lines and suggestions, open expected for an insurer, add line, remove line, match, unmatch, close. Reading needs any brokerage role; changing needs manage or admin.
- Web: a Statements section on the Commission screen.
- Not built: CSV upload, clawback of commission when a policy is cancelled or lapses (BRK-04), splits, any ledger entry for receipts.
- Tests: 25 rule, 27 wiring, 16 web. Not run: Maven, a browser.

## 0837 — Insurer commission agreements and expected commission (V1374)

Your decisions: agreements by insurer, cover type and dates; expected commission is a record with no ledger entry; the client commission invoice becomes optional per company (on by default); insurer statements and matching are not in this round.

- New tables `insbrok_commission_agreements` and `insbrok_expected_commissions`, and a new setting `client_invoice_on_activation` (default true, so nothing changes until an admin turns it off).
- Agreements: insurer, cover (blank means all covers), rate 0 to 100, start and optional end date. They are never edited: end the old one and add a new one. Overlapping agreements for the same insurer and cover are refused. Admin only to add or end; any brokerage role can read.
- Expected commission: when a policy is activated or renewed, one row per policy term is recorded: premium times the rate. The rate comes from the policy's own rate, then the insurer agreement in force on the start date (an exact cover beats an all-covers agreement, a later start beats an earlier one), then the client's default. If no rate exists nothing is recorded and a warning is logged. Cancelling a policy marks its row VOID. Nothing posts to accounting and no invoice is raised from it.
- The client commission invoice: raised on activation as before unless an admin turns it off in the settings card. If it is on and no rate is found, activation still stops with the same error as before.
- Endpoints: `GET/POST /commission-agreements`, `POST /commission-agreements/{id}/end`, `GET /expected-commissions`; `GET/PUT /settings` now also carry `clientInvoiceOnActivation`.
- Web: the Commission screen gains the invoice switch, an agreements table with an add form for admins, and an expected-commission table.
- Policies activated before this patch have no expected row; they are not back-filled.
- Tests: 21 rule tests, 20 wiring tests, 9 web tests. Not run: Maven, a browser.

## 0836 — VAT rate setting (V1373)

Your decision: VAT on commission is a per-company setting that is off (0) until set. The treatment itself is for the brokerage's own tax adviser to confirm; this patch makes no tax claim.

- New table `insbrok_settings` (one row per company; no row means 0).
- `GET /api/v1/insurance-brokerage/settings` (any brokerage role) and `PUT` (admin only).
- New commission invoices take their VAT from the setting (rate times the commission, to the cent). With the setting at 0, which is the default, invoices are exactly as before. Invoices already raised are not changed. When VAT is above 0 the ledger journal also credits VAT Output (account 2100), and if that account is missing the revenue is not posted and a warning is logged, as before.
- Web: an admin-only card on the Commission screen.
- Tests: 14 rule and 14 wiring tests (3 and 4 new), 5 web tests. Not run: Maven, a browser.

## 0835 — Safe fixes, round one (V1372)

No change to who is invoiced, how commission is worked out, or VAT.

- New `InsBrokRules` (pure): checks for cover type, premium frequency, negative money, commission 0 to 100, end after start, client type, payment against balance, and the renewal chain walk. The web screens already applied most of these; the server now does too (BRK-08).
- Quotes: the client and insurer must belong to this company and be switched on; changing a policy's insurer is checked the same way (BRK-07).
- Payments: the server refuses a payment above the balance or at zero, and each payment now leaves a row in `insbrok_commission_payments` (V1372) with who recorded it. New `GET /commission-invoices/{id}/payments`. Payments recorded before this patch show no rows; the invoice total stays correct (BRK-03, part).
- Renewal chain: now returns every term, oldest first, instead of only the policy and its direct renewal; guarded against loops (BRK-09).
- Web: a part-paid invoice now gets its colour, because the server says PARTIAL (BRK-15).
- Tests: 11 rule tests and 10 wiring tests; 3 web tests.
- Behaviour change to be aware of: existing policies or clients whose stored values break the new checks (for example a cover type outside the list) are refused on the next edit until corrected. Nothing is changed in stored data.
- Not run: Maven or Spring tests, a real browser.

## 0834 — Phase 0 audit (documentation only)

Added `BROKERAGE_STATUS.md`: what the module does today, 15 verified findings (BRK-01 to BRK-15), what from the plan is not built, and a proposed order of work.
No code, migration or behaviour changed. Nothing was run.
