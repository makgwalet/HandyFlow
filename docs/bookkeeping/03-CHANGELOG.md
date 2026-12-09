# Bookkeeping changelog

## 0476 — reconcile checks and import integrity (BK-1, BK-2; audit B1, B2, B3, B12)

**Import**
- Lines are counted, not just compared. A re-sent or overlapping statement adds only lines the books do not already hold; two real payments with the same text on one day both come in.
- Money in and money out are different lines (the old test ignored direction).
- The same file cannot be imported twice for a bank account: refused with HTTP 409 `DUPLICATE_STATEMENT_FILE`.
- Each accepted file is recorded (`bk_statement_imports`: hash, rows, imported, skipped, who) and each new bank line points at its import.
- File is read as UTF-8.
- Not changed: still CSV only; an import still moves the bank account's balance from its stored balance; no statement opening/closing balance check (audit B13).

**Reconcile to an existing journal line** now refuses (HTTP 409 `RECONCILE_NOT_ALLOWED`, with a plain sentence) unless the entry is POSTED, the line is on this bank account's tied account, the line is not already matched, it is on the right side (debit for money in, credit for money out) and the amounts agree. Bank lines have an optimistic lock, and a database unique index allows one bank line per journal line.

**Migration V1164** (re-runnable). If old data already has a journal line matched to two bank lines, the unique index is skipped with a notice and the service check still protects new matches. To list them:

```sql
SELECT journal_line_id, COUNT(*), array_agg(id)
  FROM bk_bank_transactions
 WHERE journal_line_id IS NOT NULL
 GROUP BY journal_line_id HAVING COUNT(*) > 1;
```

**Checked:** 13 rule tests pass; migration run twice and with a seeded double match on a scratch database; syntax check. **Not run:** Maven build, Spring start-up, Mockito tests, screens. Existing data imported before this patch has no import record, so re-sending an old file is stopped by the line counts, not by the file hash.

## 0477 — audit trail, month close and reopen controls (BK-3, BK-4; audit B5, B6, B7)

**Audit trail.** The module now writes to the shared audit trail (`BK_STATEMENT_IMPORTED`, `BK_BANK_RECONCILED`, `BK_JOURNAL_CREATED`, `BK_JOURNAL_POSTED`, `BK_PERIOD_CLOSED`, `BK_PERIOD_REOPENED`). Journal posting records who created and who posted, which is the evidence base for the preparer/reviewer rule (BK-8). Bookkeeping now depends on the `audittrail` module in `package-info.java`.

**Closing a month.** `GET /api/v1/bookkeeping/periods/{id}/close-check` returns the number of unreconciled bank lines dated in the month and draft journals in it. A clean month closes as before. With anything open, `POST .../close` is refused (409 `PERIOD_CLOSE_BLOCKED`) unless the body says `{acknowledge: true, note}` with a note of at least 5 characters. This is a recorded override, not a hard block, because drafts cannot be deleted today and some bank lines never get explained. The body is optional, so old callers still work for a clean month.

**Reopening.** `POST .../reopen` (still administrators only) now needs `{reason}` of at least 10 characters, else 400 `REOPEN_REASON_REQUIRED`. Who closed it and when is kept in the audit trail before it is cleared.

**History.** Every close and reopen is kept in `bk_period_events` (migration V1165) with who, when, the note and the counts at the time. `GET .../periods/{id}/events` lists them. There is no screen for the history yet.

**Screen.** Periods tab: a clean month closes at once; a month with open items shows what is open and asks for a reason; reopen asks for a reason. Replaces the browser confirm box.

**Checked:** 5 rule tests, 4 screen-logic tests (15 across the module's logic files); `tsc` clean; migration run twice and its check constraint tested on a scratch database; Java syntax check. **Not run:** Maven build, Spring start-up, Mockito tests, the screen in a browser; the three Periods component tests were written but cannot run here (no DOM).

## 0478 — duplicate retainer invoices and journal numbers per business (BK-5, BK-6; audit B8)

**Journal numbers (V1166).** Confirmed on a scratch database: with the old index, a second business's first journal (`JE-00001`) was refused because another business already held that number. The unique index is now on business plus number. Existing data is unaffected (it was already unique across all businesses).

**Retainer invoices.** Generating a retainer invoice for dates that overlap an invoice already raised for the client is refused (409 `RETAINER_ALREADY_INVOICED`, naming the invoice and dates). Back-to-back periods are fine. Time-and-materials is unchanged: entries are marked billed one by one, so a second invoice only picks up new entries. Limits: there is no way to void an invoice today, so a retainer raised by mistake blocks its period until a void or credit-note step exists; and two requests at the very same moment could both pass the check (no database rule can express it without an invoice type column).

**Audit trail** now also records `BK_INVOICE_GENERATED` and `BK_INVOICE_PAYMENT_RECORDED`.

**Audit finding B9 withdrawn.** I said the revenue journal was dated today instead of the invoice date. The invoice's issue date is also today, so they are the same; revenue on the issue date is normal. No change made.

**Checked:** 5 rule tests; migration run twice, with the collision shown before and gone after; Java syntax check. **Not run:** Maven build, Spring start-up, Mockito tests.

## 0479 — client assignments, server side (BK-7; audit B10)

**What it does.** Staff with the new `BOOKKEEPING_ALL_CLIENTS` permission see every client (as today). Anyone without it sees only the clients they are assigned to, as BOOKKEEPER, REVIEWER or MANAGER. The migration (V1167) grants `BOOKKEEPING_ALL_CLIENTS` to every role that holds any Bookkeeping permission, so nobody loses access on the day; to restrict a role, take the permission off it. `BOOKKEEPING_ASSIGN` (given to roles holding `BOOKKEEPING_ADMIN`) is needed to assign or remove people. The same approach as `ACCOUNTANT_ALL_CLIENTS`.

**Where it is enforced.**
- One request interceptor refuses (403 `CLIENT_NOT_ASSIGNED`) any staff URL that names a client (`/clients/{id}/...`), a record of a client (periods, journal entries, bank accounts, invoices, time entries, service agreements, handovers, looked up to their client in the database), or carries `?clientId=`.
- Services check requests that carry the client in the body (create bank account, log time, create journal), filter the client list and the work queue, and put the person who registers a client on it as BOOKKEEPER.
- The client portal URLs are not touched.

**API.** `GET/POST /api/v1/bookkeeping/clients/{clientId}/assignments`, `DELETE .../{assignmentId}`. Assigning and removing are written to the audit trail.

**Things to know.**
- A role created after this migration does not hold `BOOKKEEPING_ALL_CLIENTS` unless someone grants it, so its people see only assigned clients. That is the intended least-privilege default, but it will surprise a practice that adds a role and sees an empty client list.
- The daily notification sweep still tells business admins about every client's overdue items; it is not filtered.
- A person who is removed from the business keeps their assignment rows (they cannot sign in); remove them if you want a clean list.
- There is no screen for assignments yet (next patch).

**Checked:** 6 rule tests (URL recognition, filtering, roles); migration run twice with seeded roles on a scratch database (ALL_CLIENTS went to both roles, ASSIGN only to the admin role; bad role refused); Java syntax check. The checker reports two false errors on the new web configuration because it has no web library on its path; the existing Accountant configuration gives the identical two errors. **Not run:** Maven build, Spring start-up, the interceptor in a running app, any integration test of "unassigned user is refused".

## 0480 — client team screen (BK-7, screen)

Clients tab: a **Team** button on each client opens who is assigned and in which role (bookkeeper, reviewer, manager). People holding `BOOKKEEPING_ASSIGN` can add and remove people; everyone else sees the list only. A person is not offered a role they already hold on the client; a person whose account is gone shows as "Former member of staff". Staff are listed from the identity users list, as Accountant does.

**Checked:** 4 logic tests; `tsc` clean. Two component tests were added to the Bookkeeping test file but cannot run here (no DOM). **Not run:** the screen in a browser. Not done: showing the team in the client list itself, and a "my clients" filter.

## 0481 — who posts a journal (BK-8, journals; audit B4)

**What it does.** Every posted journal now records who posted it, whether that was the person who prepared it, and the reason they gave. A new per-business switch, **separate posting**, is **off by default**; an administrator (`BOOKKEEPING_ADMIN`) turns it on from the Profile tab. With it on, the person who prepared a journal can post it only by giving a reason of at least 10 characters (a one-person practice has no one else, so this is a recorded waiver, not a block: decision D2). Someone else posting needs nothing. Journals made by bank reconciliation are posted without the rule because the bookkeeper is acting on the statement; the poster is still recorded.

**How it works.** `POST /journal-entries/{id}/post` takes an optional `{reason}`. If a reason is needed and missing it answers 409 `SELF_POST_NEEDS_REASON`; the screen then shows a reason box and posts again with it. New `GET/PUT /api/v1/bookkeeping/settings`. Migration V1168 adds `posted_by`, `self_posted`, `self_post_reason` to journals and creates `bk_settings`. The audit trail entry `BK_JOURNAL_POSTED` now carries `selfPosted` and the reason; `BK_JOURNAL_SEPARATION_CHANGED` records the switch.

**Things to know.**
- Journals posted before this patch have no poster recorded.
- Reconciliation sign-off by a second person is not done; it comes with BK-10.
- The rule is only as strong as the user accounts: two people sharing a login look like one.

**Checked:** 4 rule tests; migration run twice on a scratch database, with the new columns, defaults and the ON/OFF check constraint confirmed; Java syntax check; 3 logic tests and 4 component tests (72 in the Bookkeeping folder, all passing); `tsc` clean. The two component tests added in 0480 were not run then and now pass. **Not run:** Maven build, Spring start-up, Mockito tests, the screen in a browser.

## 0482 — separate permissions for the sensitive actions (BK-9, first slice)

**What it does.** Four actions get their own permission: `BOOKKEEPING_JOURNAL_POST` (post a journal), `BOOKKEEPING_PERIOD_CLOSE` (close a month), `BOOKKEEPING_PERIOD_REOPEN` (reopen) and `BOOKKEEPING_BILLING` (generate and send invoices, record payments). Each endpoint accepts the new permission **or** `BOOKKEEPING_ADMIN`, so administrators are unchanged. Migration V1169 grants post and close to every role holding MANAGE or ADMIN, and reopen and billing to every role holding ADMIN, which is exactly who could do these things before: nobody gains or loses anything on the day. To restrict someone, take the permission off their role. The screens hide the Post, Close month, Reopen, Send, Generate and Record payment buttons from people without the matching permission.

**Things to know.**
- A role created after this migration that holds only MANAGE can no longer post journals or close months until someone grants those permissions. That is the point, but it is a change from "MANAGE can do everything day to day".
- This is a first slice. Reading, bank import and reconciliation, rules, handovers and queries still use READ/MANAGE/ADMIN; the plan's finer families are not split yet.
- Reopen and billing were already ADMIN-only; they now have their own names so they can be given separately.

**Checked:** migration run twice on a scratch database with three seeded roles (manage got post and close; admin got all four; read-only got none); Java syntax check; 2 new component tests, 74 in the Bookkeeping folder all passing; `tsc` clean. **Not run:** Maven build, Spring start-up, a real request refused for lack of the permission, the screens in a browser.

## 0483 — bank reconciliation as a signed record (BK-10; audit B13)

**What it does.** On a client's Bank tab, **Month-end reconciliation** takes a month and the statement's own opening and closing balances, and shows: money in and out on the imported lines; the statement check (opening + in − out − closing, which is zero when the import holds every line); what the books hold on the bank's ledger account at month end (posted journals only) and its difference from the statement closing; and how many lines are still unreconciled. Signing records all of it with who signed and when. If anything is not zero, or lines are open, a reason of at least 10 characters is required, and it is kept. Signing the same month again replaces the earlier record, which stays in the history marked "replaced". "Use last month's closing" fills the opening balance from the previous signed month.

**API.** `GET .../clients/{clientId}/bank-accounts/{bankAccountId}/reconciliations` (history), `GET .../figures?year=&month=&opening=&closing=`, `POST` to sign. Signing needs `BOOKKEEPING_MANAGE` or `BOOKKEEPING_ADMIN`; the client-access check applies through the URL. Audit trail: `BK_RECONCILIATION_SIGNED_OFF`. Migration V1170 creates `bk_reconciliations`.

**Things to know.**
- Signing is by one person. The "second person signs" rule exists for journals only (0481); a reconciliation shows who signed but cannot require someone else.
- Signing does not lock the month or stop later lines being imported or reconciled; the record shows the position at signing time.
- The book balance is the ledger account's total of posted journals to month end, including any opening balance journal. If the bank account is not linked to a ledger account the book figures show as not linked.
- Opening balances for the first month are typed by hand.

**Checked:** 6 rule tests; migration run twice; the figure queries run on a scratch database with seeded data (in-month money in, open count and posted-only book balance came out right; draft journals and other months excluded; a second current record for the same month is refused and allowed once the first is superseded); Java syntax check; 5 logic tests and 2 component tests (81 in the Bookkeeping folder, all passing); `tsc` clean. **Not run:** Maven build, Spring start-up, the service itself against a database (only its SQL was run by hand), the screen in a browser.

## 0484 — the month-end close check also looks at reconciliations and client queries (Phase 3, close checklist)

**What it does.** The check the Periods tab runs before closing a month now lists four things instead of two: unreconciled bank lines, draft journals, **active bank accounts with no current signed reconciliation for that month** (0483), and **client queries still unanswered**. Any of them needs the same acknowledgement and written reason as before; with none, the month closes straight away. The period history and audit trail (`BK_PERIOD_CLOSED`) record the new counts too (the history table itself still stores only the first two).

**Things to know.**
- Client queries carry no month, so the check counts the client's whole list of open queries, not only those raised in the month being closed.
- A client with no bank accounts at all is not held up by the reconciliation item.
- This is a warning-with-reason, not a hard stop, for the same reason as before: there is no way to delete a draft or force a client to answer.
- Not built: a separate checklist screen, manual checklist items (for example "client confirmed balances"), and VAT.

**Checked:** 1 new rule test (6 in the file); the two new counting queries run by hand on a scratch database (a month with a current signed reconciliation counts 0 unsigned accounts, one without counts 1; open-query count runs); Java syntax check; 1 new logic test (82 in the Bookkeeping folder, all passing); `tsc` clean. **Not run:** Maven build, Spring start-up, the close check against a running app, the screen in a browser.

## 0485 — work queue shows when each client's books are due (Phase 3, deadlines)

**What it does.** Each client row on the work queue now has a **Books due** column. It takes the oldest month before this one that is still open (a month not closed, or a month with unreconciled bank lines) and shows when its books were due: the practice's **due day** of the following month. Past that day the cell turns red and says how many days overdue. The practice sets the due day (1 to 28, default 10) on the Profile tab (administrators; audit trail `BK_CLOSE_DUE_DAY_CHANGED`). A client that is overdue counts as outstanding, so it shows even when nothing else is waiting. Migration V1171 adds `close_due_day` to `bk_settings`.

**Things to know.**
- Calendar days only: weekends and public holidays are not skipped.
- One due day for the whole practice, not per client or per service agreement.
- Open months come from the periods table and from unreconciled bank lines. A month with no activity at all is never counted. A closed month that later gets a new unreconciled line counts again.
- The queue is still ordered by backlog, not by how overdue a client is.
- The due date is not yet used for notifications or reminders.

**Checked:** 4 rule tests; migration run twice with the 1-to-28 constraint confirmed; the oldest-open-month query run by hand on a scratch database (a closed month and a future month were ignored, the open October was found); Java syntax check; 2 logic tests and 2 component tests (86 in the Bookkeeping folder, all passing); `tsc` clean. **Not run:** Maven build, Spring start-up, the work queue endpoint against a database, the screens in a browser.

## 0486 — clients see and answer the practice's requests on the portal (Phase 3, portal)

**What it does.** The client portal has a new **Requests** tab (with a count of open ones). It lists what the practice has asked for through the existing client queries, a missing document or a question, newest first, with the bank line it is about when there is one (date, description, amount). The client taps Answer and says what happened and/or where the document can be found, and sends it. The request becomes ANSWERED and shows on the practice's Queries tab as it already does for answers entered by staff; the practice then closes it. `GET /api/v1/bookkeeping/portal/me/requests`, `POST .../requests/{id}/answer`. The client is the one the portal login is granted; no client id is accepted from the request, and another client's request answers "not found". The audit trail records `BK_CLIENT_REQUEST_ANSWERED` with the portal user. No migration.

**Things to know.**
- **No file upload.** The client types where the document is (for example "emailed on 3 December"); the file itself is not attached. An upload needs a decision on where client files are stored.
- The practice is not notified when a client answers; they see it on the Queries tab and in the work queue's open-query counts falling.
- Staff cannot yet create requests from anywhere but the existing Queries tab, and there are no reminders for requests left unanswered.
- A client can answer only an open request, once. A wrong answer needs the practice to reopen it, which is not built (closing is).

**Checked:** the listing query run by hand on a scratch database (open first, answered next, closed and another client's excluded); the "answer another client's request" update touches no rows; Java syntax check; 4 logic tests; `tsc` clean. **Not run:** Maven build, Spring start-up, the endpoints with a real portal login, the portal screen in a browser or any component test of it.

## 0487 — compliance calendar (Phase 3)

**What it does.** A new **Deadlines** section under Overview lists what the practice has to get done for its clients, across every client the person may see: overdue first, then due soon (within 7 days), then upcoming, with the last 90 days and next 60 shown. Each row can be marked done for that due date, or the deadline removed for that client. Staff with manage rights add a deadline for a client: a name, and how often it falls due (every month, every three months from a chosen month, once a year in a chosen month, or one time on a date) with a due day. A day that does not exist in a short month falls on that month's last day. Nothing is preloaded: **the practice types every due day itself, and the screen makes no claim about statutory dates.** Marking done and adding and removing are written to the audit trail (`BK_DEADLINE_DONE/ADDED/REMOVED`). Migration V1172 adds `bk_compliance_items` and `bk_compliance_done`. API under `/api/v1/bookkeeping/compliance/calendar` and `/clients/{clientId}/compliance`; the client-access check applies through the URL, and the calendar only lists clients the person may see.

**Things to know.**
- A deadline counts only from the day it was created, so adding a monthly one does not produce a run of past misses. Occurrences older than 90 days that were never ticked drop off the screen.
- Calendar days only: weekends and public holidays are not moved.
- Only active clients are shown.
- Done is per due date and cannot be undone from the screen; there is no editing of a deadline (remove and add again).
- No reminders or notifications yet, and no link to the work queue's "Books due" column.
- No templates for common returns; that needs verified statutory dates, which I have not put in.

**Checked:** 7 rule tests (monthly with month-end clamping, quarterly anchors, annual, one-off, window edges, states, validation); migration run twice with the frequency constraint confirmed; the done-once behaviour and the active-client query run by hand on a scratch database; Java syntax check; 7 logic tests and 3 component tests (98 in the Bookkeeping folder, all passing, plus the navigation tests); `tsc` clean. **Not run:** Maven build, Spring start-up, the endpoints against a database, the screen in a browser.

## 0488 — aged debtors (Phase 4)

**What it does.** A new **Aged debtors** section under Billing the client shows what each client owes the practice, split into not yet due, 1–30, 31–60, 61–90 and over 90 days past the due date, with a total per client, the oldest invoice's days late, and a grand total. Above the table: total owed, the share that is more than 30 days late, and how many clients are over 60 days late. Clicking a client opens their invoices. An invoice counts when it has gone out (not draft), is not paid, void or cancelled, and has a balance; the amount counted is total less paid, so part payments reduce it. Only clients the person may see are included. `GET /api/v1/bookkeeping/debtors`. No migration.

**Things to know.**
- It is as at today only; there is no "as at a past date" because later payments would make an old date wrong.
- Ageing is from the invoice due date in calendar days.
- Invoices are not yet sent as reminders from here; chasing is manual. A chase action would need decisions on wording and who is told.
- VAT is included in the amounts (they are invoice totals).
- Invoice numbers are already unique per practice because they carry the practice's code, so the shared-index problem found for journals (0478) does not apply to them. I checked this because the unique index is global.

**Checked:** 2 rule tests (bucket edges at 0, 30, 60 and 90 days; which statuses are owed); the base query run by hand on a scratch database with sent, part-paid, paid and draft invoices; Java syntax check; 2 logic tests and 2 component tests (146 across the Bookkeeping and navigation tests, all passing); `tsc` clean. The existing billing controller test needed a mock for the new service and was updated; it was not run (no Spring test run here). **Not run:** Maven build, Spring start-up, the endpoint against a database, the screen in a browser.

## 0489 — practice profitability: effort and revenue per client (Phase 4)

**What it does.** A new **Profitability** section under Billing the client (people with `BOOKKEEPING_BILLING` or `BOOKKEEPING_ADMIN`) shows, for a date range (default the last 90 days), each client's hours logged, the value of billable time at the rates recorded on the entries, how much of that was billed, left unbilled or written off, the "billed share" of the time's value, the amount invoiced (before VAT, by issue date, excluding draft, void and cancelled) and invoiced revenue per hour logged, with a total row. Clients with no time and no invoices in the range are left out. A banner names clients where more than a fifth of the time's value is unbilled or written off. `GET /api/v1/bookkeeping/profitability?from=&to=` (range up to 800 days).

**Things to know.**
- **This is not profit.** Bookkeeping holds no staff cost or overhead figures, so only effort and revenue are reported. Adding cost needs a decision on where staff cost rates come from.
- Time is counted by the date it was worked and invoices by issue date, so a month's work billed next month shows in different ranges. Billed time value and invoiced revenue will not match when retainers or fixed fees are invoiced, or when rates changed.
- "Per hour" divides everything invoiced by all hours logged, including non-billable hours.
- Restricted to billing roles because it shows rates and revenue for every client; clients the person may not see are left out.

**Checked:** 4 rule tests; the report query run by hand on a scratch database (entries outside the range excluded; non-billable hours counted in hours but not time value; billed, unbilled and written-off split correctly; draft invoice excluded). That run caught a wrong placeholder count in my first Java version, now fixed and recounted (15). Java syntax check; 4 logic tests and 2 component tests (152 across the Bookkeeping and navigation tests, all passing); `tsc` clean. The billing controller test was updated with a mock for the new service; it was not run. **Not run:** Maven build, Spring start-up, the endpoint against a database, the screen in a browser.

## 0490 — Bookkeeping tiers and limits, server side (D4, Phase 4)

**What it does.** Adds Bookkeeping to the shared module tier book the way Internal Audit was added (V1162): five tiers (Solo, Starter, Growth, Business, Enterprise) with the plan's proposed monthly prices (R349, R799, R1,699, R3,499 excl. VAT; Enterprise negotiated), all **unapproved**, so nothing bills from them. Limits per tier: active client files 5 / 20 / 60 / 200 / none, and people with Bookkeeping access 1 / 3 / 8 / 20 / none. A new setting per practice, set by a platform administrator, is **OFF** by default (limits shown only), **MONITOR** (going past a limit is noted in the audit trail, nothing refused) or **ENFORCE** (adding a client file, or reactivating an inactive one, is refused with 409 `BK_TIER_LIMIT` at the limit). A practice with no tier assigned has no limits, as today. The tier itself is assigned with the existing module tier endpoints. Endpoints: `GET /api/v1/bookkeeping/entitlements` (anyone with Bookkeeping read), and `GET`/`PUT /api/v1/admin/bookkeeping/tenants/{tenantId}/entitlement` (platform administrator). Migration **V1173**.

**Things to know.**
- **People are counted and shown, not enforced.** Enforcing needs the shared `TierLimitGate` hook, which Internal Audit already implements; a second implementation would stop the application starting. Enforcing people for both modules needs one shared change to that hook, not done here.
- Only adding or reactivating a client file can ever be refused. Reading, journals, reconciliations, closing a period and the audit trail are never limited, and nothing existing is hidden, archived or deleted.
- Tier assignment, prices and limits are proposals from the plan, not checked against the market, and the tax and VAT treatment of the prices has not been reviewed.
- "People" means active users holding any `BOOKKEEPING_` permission through a role. Client portal users are not counted. Pending invitations are not counted (unlike Internal Audit, which has the hook).
- No screen yet; a read-only panel in the Profile would follow.

**Checked:** 5 rule tests (bands at 80 and 100 percent, only ENFORCE refuses, missing limit never blocks, next tier that fits); the migration run twice on a scratch database (re-runnable, zero limit rejected by the constraint, seeded tiers, limits and unapproved prices read back); the tier, client file count, enforcement and price queries run by hand; Java syntax check. **Not run:** Maven build, Spring start-up, the endpoints against a database, the people count query (the scratch database has no users or roles tables), the full V638 migration on the scratch database (it stopped at an unrelated warehousing seed after creating the tier tables; the Bookkeeping migration does not depend on that part), and no screen.

## 0491 — revised Bookkeeping tier table (replaces the figures in 0490)

**What it does.** Replaces the first proposal with the revised table: Solo R449, Practice R1,290, Firm R3,490 and Enterprise from R9,500 (negotiated), monthly, excl. VAT, all still **unapproved**. Limits become **included allowances**: client files 15 / 60 / 250 / unlimited and users 2 / 5 / 15 / unlimited, with the price of each extra stored (client R25 / R20 / R15; user R149 / R149 / R129). The tier panel data now returns, per measure, the extra price and what the extras would cost this month. Starter, Growth and Business from 0490 are switched off, with their unapproved prices and limits removed. Migration **V1174** (run twice on a scratch database).

**Things to know.**
- **Not built from the table:** feature gating by tier (maker-checker, OCR, packages, client teams, API and so on are not switched by tier); OCR page allowances (no OCR exists); billing of extras (the amount is calculated and shown only); Enterprise client bands from 800 and the R10–R12 extra client price (stored as no fixed price). Many listed features do not exist yet, see the gap list.
- ENFORCE now means a hard cap at the included allowance. Since the table prices extras instead of refusing them, OFF or MONITOR is the natural setting; ENFORCE is only for a practice that wants a cap.
- The "R329 flat today" and the market comparison in the proposal are not checked here.

**Checked:** 6 rule tests (new: extra charge); V1174 run twice on a scratch database and read back (tiers, active flags, prices, allowances); Java syntax check. **Not run:** Maven build, Spring start-up, the endpoints, any screen.

## 0492 — opening balances from a trial balance, server side (client take-on)

**What it does.** Two endpoints under `/api/v1/bookkeeping/clients/{clientId}/opening-balances` (Bookkeeping manage or admin): `POST /preview` checks a trial balance (rows of account code, debit, credit, and an as-at date) against the client's chart without saving anything, and `POST` saves it as **one draft journal** (reference "OPENING BALANCES") through the ordinary journal service. So the usual rules apply: the period must be open, the journal still has to be posted, and the separation-of-duties setting and audit trail work as for any journal. No migration.

**What it refuses, naming the row.** Unknown account code; a negative amount; both a debit and a credit on one row; more than two decimals; a code listed twice; nothing to post; and a trial balance that does not balance (the difference is shown, and **nothing is balanced or plugged for the person**). Zero rows are skipped and counted. A client can have only one opening balances journal (409 `BK_OPENING_EXISTS`) until that draft is deleted.

**Things to know.**
- Accounts must already exist on the client's chart; this does not create accounts. Chart templates and a chart import from Sage or Xero are not built.
- It does not set the existing "opening balance" field on accounts or a bank account's opening balance; the amounts live in the journal only. A bank opening balance is therefore not yet handled, so a bank reconciliation's opening figure is still typed in.
- An opening journal that has been posted can be found by its reference, but there is no reverse step in Bookkeeping yet, so a posted mistake cannot be undone from here.
- The "already exists" check counts any non-deleted journal with that reference, including posted ones.
- No screen and no CSV or Excel upload yet; rows are sent as JSON.

**Checked:** 5 rule tests (balanced, unbalanced with difference, zero rows, each bad-row message, nothing to post); the "already exists" query run by hand on a scratch database; Java syntax check. **Not run:** Maven build, Spring start-up, the endpoints against a database, creating the journal through the service, any screen.

## 0493 — opening balances screen (client take-on)

**What it does.** A new **Opening balances** section under Client books (Bookkeeping manage or admin). Pick a client, choose the as-at date, paste rows from Excel or upload a CSV, and press **Check**. The server's check is shown: each account code with its debit and credit, totals, and any problem by row. **Save as draft journal** is only enabled when the check is clean, balanced, the date is chosen and the client has no opening journal yet; the saved journal's number is shown and it is then posted under Journals as usual.

**What it reads.** Comma, semicolon or tab separated. With a heading row it finds the code, debit, credit (or a single balance) columns by name; without one, two columns are code and balance, three are code, debit and credit, four or more are code, name, debit and credit. A single balance column reads positive as debit and negative as credit. Amounts such as `1 234,50`, `1,234.50`, `R1234.5`, `(250.00)` and `250.00-` are read. **It refuses to guess** an amount it is unsure of: `1.234` could be 1,234 or 1.234, so the line is named and nothing is sent.

**Things to know.**
- Account codes must already exist on the client's chart; unknown codes are reported, not created. Chart templates and a chart import are still not built.
- Still no bank opening balance, no reverse step for a posted opening journal, and no Excel (.xlsx) upload: copy the cells and paste, or save as CSV.
- A file is read in the browser as text; a CSV in an unusual character set may show odd characters in names, which are not used.

**Checked:** 11 logic tests (number styles, each column layout, quoted commas, unreadable lines named, readiness rule); 4 component tests (check then save, unbalanced refused with the reason shown, unreadable line stops before the server, no date no save); 167 across the Bookkeeping and navigation tests, all passing; `tsc` clean. **Not run:** the screen in a browser, a real file upload, the Maven build, or the endpoints against a database (so the screen and server have not been run together).

## 0494 — chart templates and chart import, server side (client take-on)

**What it does.** Three endpoints under `/api/v1/bookkeeping/clients/{clientId}/chart`: `GET /templates` lists five starter charts (Services and consulting, Retail and trading, Construction and contracting, Property and rentals, Non-profit organisation; 11 to 15 accounts each); `POST /preview` shows what a template or an imported list of accounts would add, which codes are already on the chart, and any problems by row, without saving; `POST /apply` adds them (Bookkeeping manage or admin). An import row is code, name, type and an optional subtype. Type words from other packages are mapped (for example Current Assets, Income, Cost of Sales, Capital). Added accounts are recorded in the audit trail. No migration.

**Add-only.** An account whose code is already on the chart is left exactly as it is (not renamed, retyped or removed) and listed as already there, so nothing already posted to can change meaning. Any problem row (bad code, no name, unknown type, a code listed twice, more than 1,000 rows) stops the whole apply, with the row named. Template codes were checked against the standard chart so none clash.

**Things to know.**
- The standard chart is made first if the client has none yet, exactly as opening the chart already does. So a practice that imports a client's own chart still gets the standard accounts alongside it; there is no delete or hide account step yet.
- **Found, not changed:** the existing "add a custom account" endpoint does not do that, so the first account added to a never-opened chart stops the standard chart from ever being made. It is only reachable if an account is added before the chart is first opened. A one-line fix is available; I have not changed existing behaviour without being asked.
- The templates are generic starting points assembled for this build, not reviewed by an accountant, with no tax or AFS mapping.
- No screen yet, and a Sage or Xero chart export has not been tried; the type mapping is from the usual words used.

**Checked:** 6 rule tests (type mapping, add-only, each bad-row message, nothing to add, every template clean and not clashing with the standard chart); Java syntax check. **Not run:** Maven build, Spring start-up, the endpoints against a database, saving accounts, any screen.

## 0495 — chart setup screen (client take-on)

**What it does.** On a client's **Chart of accounts** page, people with Bookkeeping manage or admin get a "Set up the chart from a template or a list…" panel. Choose a starter chart (the five from 0494, with their account counts) or paste or upload the client's own list, press **See what would be added**, and review: the new accounts (code, name, type), the codes already on the chart that will be left as they are, and any problem by row. **Add these accounts** is only enabled when the check is clean and there is something to add; afterwards it says how many were added and how many were left alone, and the chart refreshes.

**What it reads.** Comma, semicolon or tab separated. With a heading row it finds code (or account no), name (or description), type (or category) and subtype by name; without one the columns are code, name, type and an optional subtype. Type words are sent as written and the server maps them (Income, Cost of Sales, Capital and so on); an unknown type is reported by row and nothing is added.

**Things to know.** Add-only: nothing already on the chart is changed. The import's own account types are not guessed on this screen. No `.xlsx` upload (paste the cells or save as CSV). The shared delimiter and line-splitting helpers moved into the opening balances logic file so both screens read files the same way.

**Checked:** 7 logic tests (columns by heading in any order, no heading, subtype column, a line missing its code or name named, empty input, readiness, the added message); 3 component tests (template preview then add, an import with a server problem blocks the add, hidden from read-only people); 177 across the Bookkeeping and navigation tests, all passing; `tsc` clean. **Not run:** the screen in a browser, a real file upload, a real Sage or Xero export, the Maven build, the endpoints against a database.

## 0496 — bank files with other columns: a column mapper with preview

**What it does.** On a client's **Bank lines** screen (manage or admin) a new "Import a file with other columns…" panel. Choose the file; it finds the heading row (ignoring account details above it), guesses which column is the date, description, reference and amount (or separate debit and credit columns) and how dates are written, and shows the choices as drop-downs to confirm or change. A preview shows the first 8 lines and a count. **Import these lines** is only enabled when every line reads cleanly. It then builds the ordinary Date, Description, Reference, Amount file and sends it through the **existing import**, so the same duplicate counting, the same-file refusal and the audit trail still apply. No server change, no migration.

**What it reads.** Comma, semicolon or tab separated; dates as `2026-03-01`, `20260301`, `01/03/2026`, `3/1/2026`, `1 Mar 2026`, with or without a time; amounts like `-1 250,50`, `1,234.50`, `(250.00)`, `250.00-`. With debit and credit columns the amount is credit less debit. Rows with no date that read like a balance or total line are left out and counted; any other unreadable line is named by its line number and stops the import. Impossible dates (31/02) are refused.

**Things to know.**
- **No bank's layout is assumed.** I do not have sample exports from FNB, ABSA, Standard Bank, Nedbank, Capitec, Investec or TymeBank, so there are no named profiles; the columns are found by heading and always shown for you to confirm. The mapping is not remembered between imports.
- Dates such as 03/04/2026 are read day first unless other lines in the file prove month first; when it cannot tell, it says so. Check the preview.
- A single amount column with a separate DR/CR or in/out indicator column is not supported; use the debit and credit columns if the bank gives them.
- The file's text is rewritten into the standard file, so the same real file imported through this panel twice is refused as the same file, but the same file imported once here and once through the plain CSV button would not be recognised as the same.
- No OFX or QIF, no closing-balance check at import (the reconciliation record covers closing balances), and no .xlsx.

**Checked:** 12 logic tests (each date style and impossible dates, day or month first detection, details above the heading, debit and credit columns, no heading, ambiguous dates, balance rows skipped, unreadable lines named, no guessed column, output quoting, UTF-8 base64); 2 component tests (debit and credit file mapped, previewed and sent as the standard file; an unreadable line blocks the import); a sample of the file the mapper writes (quoted comma, doubled quote, empty reference, negative amount) run through the real Java statement parser, which read it correctly (that check is not saved in the repository); 191 across the Bookkeeping and navigation tests, all passing; `tsc` clean. **Not run:** the screen in a browser, any real bank export, the full import against a running server and database, the Maven build.

## 0497 — fix: a first custom account no longer stops the standard chart being made

**What it fixes.** Found while building 0494: "add a custom account" did not make the standard chart first, so for a client whose chart had never been opened, the first custom account added meant the standard accounts (bank, receivables, VAT control and so on) were never created for that client. It now makes the standard chart first when the client has no accounts, exactly as opening the chart does, then adds the account. Nothing changes for a client that already has a chart. No migration.

**Checked:** Java syntax check only. **Not run:** a test, the Maven build, the endpoint against a database. The reachable case is narrow (adding a custom account before the chart is ever opened), and the screen always opens the chart first, so most users would not have hit it.

## 0498 — reversing a posted journal, server side

**What it does.** `POST /api/v1/bookkeeping/journal-entries/{id}/reverse` with a reason and an optional date (people with `BOOKKEEPING_JOURNAL_POST` or `BOOKKEEPING_ADMIN`). It makes a **new posted journal with every debit and credit swapped**, dated the original date unless another is given, reference "REVERSAL OF J-n". Nothing is edited or deleted: the reversal and the original are linked both ways, the reason is kept on the reversal, and the audit trail records it. The journal responses now carry `reversesEntryId`, `reversedByEntryId` and `reversalReason`. Migration **V1175** (three columns, a unique index so a journal can be reversed only once even if two people try at once, and a check that a journal cannot reverse itself).

**It refuses, in plain words:** a draft journal (delete it instead); a journal that is itself a reversal; one already reversed; one with a bank line matched to it ("unmatch the bank line first"); no reason of at least 10 characters; a date before the original journal's; and a date in a closed month.

**Things to know.**
- **Bank-categorised journals cannot be reversed yet.** Categorising a bank line creates a posted journal and matches the line to it, so reversing it needs the bank line unmatched first, and unmatching does not exist yet. That is the next patch.
- The person reversing has in effect made and posted the reversal alone, so it is recorded as self-posted with their reason, whatever the separation setting. It needs the journal-posting permission.
- Two people reversing the same journal at the same moment: the second is stopped by the database and would show as a general error rather than the friendly message.
- No screen yet. A reversal posts to the month of its own date, which may differ from the original's month.

**Checked:** 8 rule tests (each refusal, same-day allowed); V1175 run twice on a scratch database, and a second reversal of the same journal and a journal reversing itself both rejected by the database as intended; Java syntax check. **Not run:** the Maven build, the endpoint against a database, creating a reversal through the service (the swap of lines, the linking and the audit record are untested), any screen.

## 0499 — unmatch a bank line, and undo a categorisation (server side)

**What it does.** Two endpoints on a client's bank lines. `POST /bank-transactions/{id}/unmatch` (manage or admin) takes a matched line back out of its match with a reason; the journal is **not touched** and can be matched again. `POST /bank-transactions/{id}/undo` (journal-posting permission or admin) undoes a categorisation: it removes the match and **reverses the journal that this very line created** (using 0498), in one step, in one transaction. Both record the reason and who did it in the audit trail. Migration **V1176**: bank lines now remember the journal they created when categorised (`booked_journal_id`).

**It refuses, in plain words:** a line that is not matched; a line in a **closed month** (reopen the month first); no reason of at least 10 characters; and for undo, a line that was matched to a journal that already existed or was categorised before this was recorded ("that journal was not made from the line, use Unmatch").

**Signed-off months.** If that month's bank reconciliation had been signed off, the change is allowed but the answer says so (`reconciliationNeedsSigning` and a message): the signed record no longer matches the lines, so check it and sign it off again. The old record stays for history. The audit entry notes that a signed reconciliation was affected.

**Things to know.**
- Lines categorised **before this patch** have no recorded journal, so they can only be unmatched; an unmatched line whose journal was made from it leaves that posted journal in the books, and categorising the line again would make a second journal. To correct such a line, reverse the journal first (0498, after unmatching) and then re-book it.
- Undo reverses on the line's own date. If a reversal cannot be made (for example the journal was already reversed by hand), the whole undo is rolled back and nothing changes.
- Bank lines in the list now carry `bookedJournalId`, so the screen can show Undo only where it works.
- No screen yet.

**Checked:** 5 rule tests (matched, open month with a reason; not matched; closed month; reason rules; the advice message); V1176 run twice on a scratch database; the "signed reconciliation for that account and month" query run by hand (March found, April not); Java syntax check including the project-sources pass. **Not run:** the Maven build, the endpoints against a database, unmatch and undo through the services (the transaction rollback, the reversal and the audit record are untested), any screen.

## 0500 — screens for reversing a journal, unmatching a bank line and undoing a categorisation

**What it does.** **Journals:** a posted journal gets a **Reverse** button (people with the journal-posting permission). It opens a panel asking why (at least 10 characters) and for an optional date (blank means the journal's own date); on success it says which journal the reversal is. A journal and its reversal show "Reversed by J-n" and "Reversal of J-n", and neither offers a second reversal. **Bank lines:** a categorised line gets **Unmatch** (manage or admin), and a line that this screen's categorisation made gets **Undo categorisation** (journal-posting permission). Both ask why, say what they will do ("removes the match only; the journal stays as it is" or "removes the match and reverses the journal this line created"), and show the server's reason if it refuses (for example a closed month or a bank line still matched). If the month's bank reconciliation had been signed off, the message tells the person to check it and sign it off again. Uses the endpoints from 0498 and 0499.

**Also fixed.** The journals list was missing a React list key (it printed a warning in every test run); the rows are now keyed properly.

**Things to know.**
- Lines categorised before 0499 show Unmatch but not Undo (their journal was not recorded). To correct one: Unmatch it, then Reverse its journal under Journals, then book it again.
- The Reverse button is offered on every posted journal that has not been reversed; if a bank line is matched to it, the server refuses with the reason. The screen does not look up bank matches itself.
- Not built: delete a bank line, split a line over several accounts, edit a draft journal.

**Checked:** 6 logic tests (reason length, request bodies, what can be reversed, the reversal note, when undo is offered, messages); 8 component tests (reverse with a reason and a result message; the link between a journal and its reversal and no second reversal; the server's refusal shown; hidden without the permission; unmatch with a signed-reconciliation message; undo only where the line made the journal and the reversal reported; the server's refusal shown; hidden for read-only people); 205 across the Bookkeeping and navigation tests, all passing and no longer printing the key warning; `tsc` clean. **Not run:** the screens in a browser, the screens against the server (0498 and 0499 have not been run), the Maven build.

## 0501 — financial year end: checklist and a draft closing journal (server side)

**What it does.** Three endpoints under `/api/v1/bookkeeping/clients/{clientId}/year-end`. `PUT` (manage or admin) records the month the client's financial year ends. `GET` (read) gives, for the twelve months ending in that month (default: the latest year to have ended, or to be ending this month; or `?endYear=`), the **revenue, expenses and net profit or loss from posted journals**, a list of warnings, whether a closing journal can be drafted and why not if it cannot, and the number of any closing journal already made. `POST /closing-journal` (manage or admin) **drafts** the closing journal, dated the last day of the year: one line per revenue or expense account with a balance, putting it back to nil, and a line to retained earnings (account code 3100) for the profit (credit) or loss (debit). It is a draft: it still has to be checked and posted like any journal, and the months closed in the usual way. Migration **V1177** (the year end table, and a unique index so a client has only one closing journal per year even if two people press the button at once).

**Warnings, not stops:** draft journals in the year (left out of the figures, as only posted journals count), bank lines not categorised, and earlier months still open. **It will not draft** when the year end month is not set, a closing journal for that year already exists, the client has no account 3100, the last month of the year is closed (the journal goes in that month; reopen it first), or there is no revenue or expense to close.

**Things to know.**
- **This is not a full year end.** It only moves the year's revenue and expenses to retained earnings. It does not calculate income tax, depreciation, accruals, prepayments or stock, produce statements, or lock the year.
- Retained earnings is taken to be account code **3100** (the standard chart's). A client whose retained earnings sits under another code is told to add 3100 rather than being guessed at.
- Only accounts whose type is Revenue or Expense are closed. Journals already reversed net out, since both sides are posted.
- Opening balances for the next year do not need carrying forward by journal here: balance sheet accounts simply keep running. This was not checked against how reports will later be built (D1).
- No screen yet.

**Checked:** 8 rule tests (the twelve months and a leap year, a profit and a loss each closed to balanced lines, zero balances and other types ignored, a break-even year, each reason a draft is refused, the warnings, the default year); V1177 run twice, the month check and the one-closing-journal index rejecting a duplicate; the balances query run by hand on seeded data (posted only, inside the year only, a reversed pair netting to nil, a draft excluded) and the drafts count; Java syntax check including the project-sources pass. **Not run:** the Maven build, the endpoints against a database, drafting a closing journal through the service, the other counts queries by hand (unreconciled lines, earlier open months), any screen.

## 0502 — financial year end screen (front end)

**What it does.** A "Year end" section in Client books (read, manage or admin). Choose the month the client's year ends and save it (manage or admin), pick the year, and see revenue, expenses and net profit or loss from posted journals, the server's warnings, and why a closing journal cannot yet be drafted if it cannot. "Draft closing journal" saves the draft and says to check and post it under Journals. If one already exists its number is shown and the button stays off. Someone with read access only sees the figures and no buttons. It shows what the server says and decides nothing itself.

**Not included:** tax, depreciation, accruals, statements or locking the year (see 0501); a link from the message to the journal; showing which months are still open.

**Checked:** 4 logic tests and 5 screen tests (figures and warnings then drafting, a refusal with its reason, an existing closing journal, setting the month, read-only view); the bookkeeping front end suite (170 tests) passes; `tsc` shows no errors in these files. **Not run:** the screen in a browser, or against the server.

## 0503 — plan and allowances panel in Profile (front end)

**What it does.** Profile now ends with a read-only "Plan" panel from the existing `GET /api/v1/bookkeeping/entitlements` (0490): the plan name, what is used against each allowance, what each extra costs and how many are over, a warning with the next plan that would cover current use, and the server's note on whether anything is blocked. A monthly price is shown **only once approved**; a proposed price is never shown. If the response is not recognised the panel shows nothing. It changes no plan and no setting.

**Not included:** changing plan, an admin screen for the off, monitor and enforce setting, or billing of extras (all still off).

**Checked:** 4 logic tests and 2 screen tests (allowances and extras with an unapproved price hidden; an approved price shown); the bookkeeping front end suite (176 tests) passes; `tsc` shows no errors in these files. **Not run:** the panel in a browser or against the server.

## 0504 — delete a draft journal

**What it does.** A draft journal can now be deleted (manage or admin): `POST /api/v1/bookkeeping/journal-entries/{id}/discard`, with an optional reason. Until now a wrong draft, such as opening balances or a year end closing journal, could not be thrown away, though both screens told people to delete it. The Journals screen shows "Delete draft" on drafts, asks once more, and says so if the server refuses. It is a soft delete: the row stays with a deleted time, and the audit trail records who, the journal number, the total and the reason (`BK_JOURNAL_DISCARDED`). Because the opening balances and closing journal checks ignore deleted rows, the draft can then be made again. No migration.

**Refused:** a posted journal (it is reversed instead, so the record stays), and a draft with a bank line matched to it (unmatch the line first).

**Not included:** editing a draft in place (delete it and make it again); deleting a bank line; splitting a bank line over several accounts.

**Checked:** 4 rule tests; 3 logic and 5 screen tests (delete with and without a reason, Cancel sends nothing, not offered for a posted journal or without manage, the server's refusal shown); the bookkeeping front end suite (184 tests) passes; `tsc` shows no errors; Java syntax check including the project-sources pass; on the scratch database a closing journal reference can be used again once the earlier draft is marked deleted. **Not run:** the Maven build, the endpoint, the service against a database (including the audit record and the bank-match check), the screen in a browser.

## 0505 — delete a mistaken bank line

**What it does.** An imported bank line that should not be there (for example imported twice) can be deleted (manage or admin): `POST /api/v1/bookkeeping/clients/{clientId}/bank-transactions/{id}/delete` with a reason of at least 10 characters. The Bank lines screen shows "Delete line" on lines not yet categorised, asks for the reason, and says if the server refuses. The bank account's balance is put back by the amount. No journal is touched. The audit trail (`BK_BANK_LINE_DELETED`) keeps the date, description, reference, amount, type, bank account and import the line came from, who deleted it and why. No migration.

**Refused:** a line matched to a journal (use Unmatch or Undo categorisation first), a line in a closed month, a line with an open client query about it, and no reason. If that month's bank reconciliation had been signed off the screen says to sign it off again.

**Things to know.**
- The line is removed outright, not marked deleted: bank lines have no deleted marker, and many existing queries and counts would have had to learn to skip one. The audit record is the history.
- The "balance after" shown on **later lines is not recalculated**; only the account's current balance is put back. The screen says so.
- A statement file already imported is still recorded as imported, so deleting one line does not let the same file be imported again.
- The open-query check reads `bk_client_queries.transaction_id`, which has no foreign key; the query was run by hand and returns a count.

**Not included:** splitting a line over several accounts, recalculating later balances, deleting a whole import.

**Checked:** 6 rule tests; 2 logic and 4 screen tests (delete with a reason, not offered for a matched line or to a reader, the server's refusal shown); the bookkeeping front end suite (190 tests) passes; `tsc` shows no errors; Java syntax check including the project-sources pass; the open-query count query run on the scratch database. **Not run:** the Maven build, the endpoint, the service against a database (the balance put back, the audit record, the delete itself), the screen in a browser.

## 0506 — split one bank line over several accounts

**What it does.** "Split" on a bank line not yet categorised (manage or admin) opens a panel of parts, each an account, an amount and an optional note, with "Add a part" and "Remove part" (never below two), what is left to allocate, and "Book the split", which stays off until the parts add up to the line **exactly**. Nothing is rounded or balanced for the person. On the server, `POST /api/v1/bookkeeping/clients/{clientId}/bank-transactions/{id}/reconcile-split` checks the same again and makes and posts **one journal**: a single bank-side line for the whole amount and one line per part, then matches the bank line to the bank-side line, so it behaves like any other categorisation. **Undo categorisation reverses the whole journal.** Audit action `BK_BANK_RECONCILED_SPLIT`. No migration.

**Refused:** fewer than two parts or more than 20; a part with no account, no amount, an amount of zero or less, or more than two decimal places; a part on the bank account itself; parts that do not add up (it says how much is unallocated or too much); a line already matched; a bank account not tied to the chart. A closed month is refused by the journal step as for any journal.

**Not included:** VAT split helpers (a VAT part is just another account the person chooses, with no rate worked out), saving a split as a bank rule, splitting an already matched line.

**Checked:** 11 rule tests; 5 logic tests (cents arithmetic, each message, the request body) and 5 screen tests (the button stays off with 5.00 unallocated, then enables; the request body; adding and removing parts; the server's refusal shown; not offered to a reader); the bookkeeping front end suite (200 tests) passes; `tsc` shows no errors; Java syntax check including the project-sources pass. **Not run:** the Maven build, the endpoint, the service against a database (the journal made and posted, the match, the audit record, undo on a split journal), the screen in a browser.

## 0507 — deleting a bank line now puts later balances right

**What changed.** 0505 put the bank account's balance back when a line was deleted but left the "balance after" shown on later lines wrong. Deleting a line now also moves the "balance after" of every line imported **after** it by the same amount (money in comes back out, money out goes back in), in the same transaction. The screen message no longer carries the caveat. No migration.

**Things to know.**
- "After" means saved later: lines are ordered by the time each was saved, which is the order a statement file was read in, since "balance after" is a running balance in that order. It is not date order. Two lines saved at the identical microsecond could be misjudged; the import saves them one at a time, so this is not expected.
- Lines imported before the deleted one are untouched, and so is a line with no balance recorded.
- The statement file stays recorded as imported (unchanged from 0505).

**Checked:** 3 rule tests; the update statement run on the scratch database on four seeded lines (a line before the deleted one unchanged; two after it each moved by 250.00, 1269.50 to 1019.50 and 1299.50 to 1049.50); the bookkeeping front end suite (200 tests) passes; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build, the endpoint, the service against a database (the statement as it runs inside the service, with the real timestamps from a real import), the screen in a browser.

## 0508 — void an invoice raised by mistake

**What it does.** An invoice with no payment on it (draft, sent or overdue) can be voided by someone with billing or admin: `POST /api/v1/bookkeeping/invoices/{id}/void` with a reason of at least 10 characters. The Invoices screen shows "Void" on such invoices, asks for the reason, and reports the result. The invoice stays, marked **VOID**, with who, when and why (migration **V1178**: `voided_at`, `void_reason`, `voided_by`). Any time billed on it is given back to be billed again. An **opposite entry** (debit revenue 4000, credit debtors 1100, for the invoice total) is posted to Accounting, once per invoice, using the same call that posted the invoice (`postOnceOrRecord`); Accounting itself is not edited and its public interface has no reversal call, so none was invented. The retainer "already invoiced for these days" check now ignores void invoices, so the period can be invoiced again. The screen no longer counts a void invoice as owing or offers payment on it (Debtors and Profitability already ignored VOID). Audit action `BK_INVOICE_VOIDED`.

**Refused:** an invoice with any payment on it (there is no refund step, so a paid or part-paid invoice cannot be voided here), one already void, and no reason.

**Things to know.**
- If the opposite entry cannot be posted (a missing account 1100 or 4000, a closed Accounting period) the invoice is **still voided** and the failure is queued under Accounting's posting problems; the result and screen say so, and it can be retried there. Until then Accounting still shows the revenue.
- The opposite entry is dated **today**, not the invoice date.
- If the invoice's own original posting never reached Accounting, the opposite entry would still be posted; this is not detected.
- A voided invoice can still be downloaded as a PDF and the PDF does not say void.
- Not a credit note for part of an invoice, and not a refund of a paid one.
- Client assignment is checked centrally by `BkClientAccessConfig` for `/invoices/{id}/...` (the earlier wording here said it was not; that was wrong).

**Checked:** 5 rule tests; V1178 run twice on the scratch database; 3 logic and 5 screen tests (voiding with a reason and the time given back, the Accounting advice passed on, not offered for a part-paid or void invoice nor to someone without billing, a void invoice not counted as owing, the server's refusal shown); the bookkeeping front end suite (208 tests) passes; `tsc` shows no errors; Java syntax check including the project-sources pass. **Not run:** the Maven build, the endpoint, the service against a database (the void itself, releasing time entries, the opposite entry reaching Accounting, the posting-failure path), the screen in a browser.

## 0509 — month history on the Months screen

**What it does.** Each month on the Months screen now has a "History" button (anyone who can read) that lists, newest first, when it was closed and reopened, by whom, the reason given, and for a close, how many bank lines not categorised and draft journals were still open at the time. The server already kept this (`bk_period_events`, and `GET /api/v1/bookkeeping/periods/{id}/events`) but no screen showed it. The one change on the server is that each event now also carries the person's name (`doneByName`, from the users table; empty if the user can no longer be found, and the screen then says "Someone"). No migration.

**Not included:** a client-wide history across all months, the other places a month's status can change, export.

**Checked:** 3 logic and 3 screen tests (who closed and reopened with the reason and what was open, a month with no history and Hide, shown to a reader); the bookkeeping front end suite (214 tests) passes; `tsc` shows no errors; Java syntax check; the events query with the new join run on the scratch database with a temporary users table (newest first; a person who cannot be found comes back empty). **Not run:** the Maven build, the endpoint, the screen in a browser, or the join against the real users table.

## 0510 — "Only my clients" on the client list and the work queue

**What it does.** A tick box "Only my clients" on the Clients list and on the Work queue narrows the list to the clients the signed-in person is assigned to, in any role (bookkeeper, reviewer and so on). It is off by default, so what anyone sees today does not change. A new `GET /api/v1/bookkeeping/my-clients` (read, manage or admin) returns just the ids, using the assignment lookup that already existed. It narrows what a person sees; it grants and removes no access, and people limited to their assigned clients already only see those. If the person is assigned to nobody, the screen says so and how to see everyone. If the ids cannot be fetched, nothing is hidden. No migration.

**Not included:** remembering the tick between visits, the same filter on other screens (bank lines, debtors and so on), assigning from here.

**Checked:** 4 logic tests (on, off, list not arrived, nobody assigned) and 4 screen tests (narrowing the client list and back, the nobody-assigned message, narrowing the work queue, nothing hidden if the ids cannot be fetched); the bookkeeping front end suite (222 tests) passes; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build, the endpoint, the screens in a browser.

## 0511 — fix: income accounts added from the screen were not Revenue

**The problem.** The Chart of accounts screen offered the type "Income" (stored as `INCOME`), while everything else in Bookkeeping uses `REVENUE`: the standard chart, the chart import and templates, and the year end close (0501), which only closes Revenue and Expense accounts. The server did not check the type it was given. So an income account added by hand was stored as `INCOME`, and the year end close would have left it out, leaving that income unclosed and the closing journal wrong. Any report built on account type would have missed it too. This was found while starting the reports; 0501 had not exposed it yet only because it has not been run.

**The fix.**
- The screen now offers Revenue (still labelled "Income") and shows an older `INCOME` account as Income.
- The server reads the type the same way chart import does (Income, Sales, Turnover and so on become Revenue) and refuses a type it does not understand instead of storing it.
- Migration **V1179** changes existing `INCOME` accounts to `REVENUE`. It touches no other type, so running it again does nothing.

**Not included:** any other account type that might have been typed by hand elsewhere (only `INCOME` was ever offered); journals are not touched.

**Checked:** V1179 run twice on the scratch database on seeded accounts (INCOME became REVENUE; REVENUE and EXPENSE unchanged); 3 logic tests (the types offered, labels for the new and old value, the old value no longer accepted) and 1 screen test (an income account is added as REVENUE); the bookkeeping front end suite (226 tests) passes; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build, creating an account through the service or the endpoint, the screen in a browser.

## 0512 — client reports: profit and loss, balance sheet, trial balance

**What it does.** A "Reports" section in Client books (read, manage or admin). Choose a date range (1 January to today by default) and see, for the client: a **profit and loss** for the range, a **balance sheet** as at the end date, and a **trial balance** as at the end date. `GET /api/v1/bookkeeping/clients/{clientId}/reports?from=&to=` returns them. They are read from **posted journals only**; nothing is written. No migration.

**How the figures are worked out.**
- Trial balance and balance sheet add up everything posted up to the end date. Each account lands on the debit or credit side of the trial balance by its net; accounts that net to nil are left out.
- Profit and loss covers the range and **leaves out year end closing journals**, so a year that has been closed still shows what it earned.
- The balance sheet groups by account type: assets, liabilities, equity. A line "Profit not yet closed to retained earnings" carries the revenue and expense still open at the date, so the sheet balances before a year end close. After a close that line is nil and the profit sits in retained earnings.
- Old `INCOME` accounts are read as Revenue (see 0511).

**Things to know.**
- **Working figures, not statements.** No tax, accruals, depreciation or stock unless journalled, no current and non-current split, no comparatives, no notes, and no claim to follow any reporting standard.
- Opening balances appear only once the opening balances journal (0492) is posted. The account's own "opening balance" field is not used by these reports.
- A draft journal is not counted; the screen says how many drafts are dated up to the end date.
- If a sheet does not balance (for example an account with an unrecognised type) the screen says so.
- This rests on D1 (client books stay in Bookkeeping tables), as the earlier patches do.
- No PDF or export yet; the existing per-month trial balance PDF is unchanged and still lists only that month's movement.

**Checked:** 9 rule tests (balancing, profit and loss, the unclosed profit line, after a year end close, a loss, liabilities as positive amounts, nil accounts left out, old INCOME as revenue, an empty client); the query run on the scratch database on seeded journals (a draft excluded; the closing journal counted in the cumulative figures and left out of the period figures; 5,700 / 5,000 / nil / nil as expected); 4 logic tests and 7 screen tests (the three statements, new figures when dates change, the drafts note, an unbalanced warning, a loss, no request for an impossible range, the server's refusal); the bookkeeping front end suite (237 tests) passes; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build, the endpoint, the service, the screen in a browser, the figures against a real client's books.

## 0513 — Reports as a PDF

**What changed.** The three statements from 0512 can be downloaded as one PDF: profit and loss for the dates, then the balance sheet and trial balance as at the end date. A "Download PDF" button sits beside the dates on the Reports tab.

- `GET /api/v1/bookkeeping/clients/{clientId}/reports/pdf?from=&to=` (read, manage or admin). It runs the same `BkReportService.view` as the screen, so the same client-access check applies and the figures cannot differ from what is on screen.
- The first page carries the client's name, the dates, and the working-figures wording. It also says how many draft journals are left out, and warns on the page if either statement does not balance.
- Numbers are written as on screen: two decimals, spaces for thousands, a minus sign for a negative.

**Things to know.**
- This is a first management pack, not a finished one: no cover design, no logo, no comparatives, no notes, no accountant's report, and no claim to follow any reporting standard.
- It is not saved anywhere; each download is made fresh from the posted journals.
- Nothing in the database changes.

**Checked:** 4 tests on the number format and the profit/loss word; 2 screen tests (the button asks for the PDF for the chosen dates as a file, shows the server's refusal, and is off when the dates are impossible); the bookkeeping front end suite (239 tests) passes; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build, the endpoint, the PDF itself (the PDF library is not available in the test setup, so no PDF was produced or looked at), the layout on a long chart of accounts, the screen in a browser.

## 0514 — "Only my clients" is remembered

**What changed.** The "Only my clients" tick on the client list and the work queue (0510) is now remembered in this browser, and both screens share it: tick it on one and the other starts ticked. Unticking forgets it. Default is still off, so nobody sees a narrowed list they did not ask for.

**Things to know.**
- It is stored in the browser only (key `hf-bk-only-my-clients`), per browser and not per user account, so a shared computer keeps the last person's choice until it is unticked. Nothing is stored on the server.
- If the browser blocks storage, the tick still works for that visit and is simply not remembered.
- The tick only narrows lists; it grants no access (unchanged).

**Checked:** 2 new screen tests (remembered across a reload and followed by the work queue; forgotten when unticked, and still works when storage throws); the bookkeeping front end suite (241 tests) passes; `tsc` shows no errors. **Not run:** the screen in a browser; any Java build (no server change).

## 0515 — clients can send files from the portal

**What changed.** A client answering an open request in the portal can now attach files (PDF, photo, Word or Excel) instead of only typing where the document is. The practice sees the files on the Queries tab and downloads them.

- Migration V1180 adds `bk_client_query_files` (storage key, name, type, size, who, when). The bytes go to the shared `FileStorageService`, which today is the database stand-in; the file store is unchanged and a real object store later needs no change here.
- Portal: `GET` and `POST /api/v1/bookkeeping/portal/me/requests/{id}/files`. Practice: `GET /clients/{clientId}/queries/{queryId}/files` and `GET /clients/{clientId}/request-files/{fileId}` (read access, and the client-assignment check applies).
- Rules (`BkUploadRules`): only while the request is open; up to 5 files of 10 MB per request; the file's opening bytes must agree with its name (a renamed program is refused); names are stripped of folders and control characters. Another client's request looks like one that does not exist.
- A client who has sent a file may answer with no words: the files count as the answer (`BkWorkRules.answerProblem` gained a file-count form; the old form is unchanged).
- Downloads are sent as attachments, never rendered in the browser, with no caching and `nosniff`. Each upload is audited (`BK_CLIENT_REQUEST_FILE_ADDED`).

**Things to know.**
- **No virus scan.** The check is a sanity check on the file's type, not malware protection. A scan is a separate control and is still open; consider one before opening this to real clients.
- Files are kept in the database stand-in storage, which the storage service itself says is not for real volume.
- A client cannot remove a file once sent, and the practice cannot yet delete one. Files stay with the request.
- Only the portal request answer screen and the Queries tab changed. The practice's own "Record answer" is unchanged.

**Checked:** 6 rule tests (open only, limits, programs and mismatched names, safe file names); 2 tests on the answer rule; the migration run twice and a zero-size row refused on the scratch database; 4 portal logic tests; 2 practice screen tests (list and download an answered request's file, and the empty message); the bookkeeping front end suites (247 tests) pass; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build; the upload and download endpoints; storing and reading a real file; the portal screen (it has no component test and was not opened in a browser); a large file against the server limit. The application's multipart limit is already 10 MB per file (12 MB per request) in `application.yaml`, the same as this patch's limit, so nothing was changed there.

## 0516 — reminders to clients about open requests

**What changed.** A practice can switch on a daily email to its clients' portal users about requests still open. **Off by default.** It is a switch and a number of days on the Profile tab (administrators only).

- Migration V1181: `bk_settings.client_reminders` ('OFF' or 'ON') and `reminder_after_days` (2 to 60, default 7); `bk_client_queries.reminders_sent` and `last_reminded_at`.
- The existing 09:15 daily sweep gains a fourth step (`BkClientReminderService`). For each business with reminders ON, a request is reminded once it has been open the set number of days, then again after that many more, **at most 3 times**. After that the practice follows up itself.
- One email per active portal user per client, listing the first five requests and a count of the rest. A client with no active portal login is skipped, and a request is marked reminded only after an email went out for it, so nothing repeats.
- New notification type `BK_CLIENT_REQUEST_REMINDER`, email only (the client is not a platform user, so there is no in-app inbox). Each sweep for a client is recorded (`BK_CLIENT_REMINDER_SENT`); turning the setting on or off or changing the days is recorded (`BK_CLIENT_REMINDERS_CHANGED`).
- The settings endpoint accepts `clientReminders` and `reminderAfterDays` and returns them. The two existing fields are unchanged.

**Things to know.**
- The wording is plain and makes no claim about consequences. It asks the client to reply in the portal or tell the practice if it was sent another way.
- Reminders go to the grant's invite email address, which is where the portal login was invited.
- Nothing is sent outside the daily sweep, and nothing for a business that has not switched it on. Requests already open when a business switches it on count from when they were asked, so the first run can remind about several old requests at once.
- Reminders are about open requests only. Deadline reminders (VAT due dates and the like) are not built.
- There is no screen showing which requests were reminded or when, apart from the audit trail.

**Checked:** 8 rule tests (timing of first and later reminders, the cap of 3, open only, days range, wording, shortening); the migration run twice on the scratch database with the default off and both constraints refusing bad values; the sweep's two queries run on the scratch database (they parse and return nothing on an empty set); 3 logic tests and 4 screen tests (off by default and turned on; on and turned off; days saved only when valid; hidden from a non-administrator); the bookkeeping front end suites (254 tests) pass; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build; the sweep end to end against seeded data (no email was sent, and the notification dispatch and email delivery were not exercised); the settings endpoint; the screen in a browser.

## 0517 — a second person can review a signed bank reconciliation

**What changed.** A signed bank reconciliation can now be reviewed by a second person. The review is recorded on the reconciliation: who, when, and any reason. A "Review" button sits beside each current, not-yet-reviewed reconciliation in the history; reviewed ones show the date and reason.

- Migration V1182: `bk_reconciliations.reviewed_by`, `reviewed_at`, `review_note`; `bk_settings.reconciliation_review` ('OFF' default).
- `POST /api/v1/bookkeeping/clients/{clientId}/bank-accounts/{bankAccountId}/reconciliations/{id}/review` (manage or admin, optional reason). Only the current record can be reviewed, and only once; a race that reviews it twice is refused.
- **D2 default applied, off by default.** With "Reconciliation review" switched ON on the Profile tab (administrators), the person who signed a reconciliation can review it only by giving a reason of at least 10 characters, which is kept with it. Someone else reviewing needs nothing. With the setting OFF anyone may review and who did is still recorded. This is the same approach as posting your own journal (0481).
- Audit: `BK_RECONCILIATION_REVIEWED` (with whether it was the same person) and `BK_RECONCILIATION_REVIEW_CHANGED`.
- **Correction (added after 0519):** an earlier version of this note said the reconciliation endpoints did not check client assignments. That was wrong: the central `BkClientAccessConfig` interceptor already checks every `/clients/{clientId}/...` URL. The extra check added to `BkReconciliationService.ledgerAccountOf` is a second, harmless layer and changes no behaviour.

**Things to know.**
- **Closing a month does not wait for a review.** The close check still asks only for a signed reconciliation. Making a review a close blocker would change the close check and its screen; say if you want that.
- This rests on D2 being right for you. If a sole bookkeeper should not be able to review their own work at all, that is a one-line change, but small practices could then not close.
- It is a record of who looked, not proof that they checked the figures.

**Checked:** 4 rule tests (someone else; own sign-off with and without separation; replaced and already reviewed; a reason of spaces); the migration run twice on the scratch database with the default off and the check refusing a bad value; the review queries run on seeded data (the guarded update applies once and then changes nothing); 2 logic tests and 5 screen tests (review with a reason, with none, the server's refusal, reviewed and replaced rows, the setting toggle); the bookkeeping front end suites (261 tests) pass; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build; the endpoints; the client-assignment check on these endpoints with assignments switched on; the screens in a browser.

## 0518 — edit a draft journal in place

**What changed.** A draft journal can now be corrected instead of deleted and typed again. An "Edit" button on a draft loads it into the journal form; "Save changes" updates its date, description, reference and lines. The journal number stays.

- `PUT /api/v1/bookkeeping/journal-entries/{id}` (manage or admin). Migration V1183 adds `last_edited_by` and `last_edited_at`.
- **Refused:** a posted journal (reverse it instead); a draft a bank line is matched to; a draft in a closed month; a date that moves it into a closed month; an account that is not this client's; fewer than two lines; a line with both or neither of debit and credit; a negative amount; more than two decimals; debits not equal to credits. The message names the reason.
- Recorded as `BK_JOURNAL_EDITED` with the date, words, number of lines and total before and after, and who edited it.
- **Separate posting (0481) is not weakened.** Someone who edits another person's draft counts as a preparer of it, so with that setting on they cannot post it without a reason. The original creator is kept.
- Negative amounts are refused here. Creating a journal still accepts them, which is a gap in creating, not in editing; say if you want it closed.

**Things to know.**
- The edit replaces the lines (the old lines are removed and new ones written), so line ids change. Nothing else points at a draft's lines, which is why a draft with a bank match is refused.
- No history of earlier versions beyond the before-and-after summary in the audit trail.
- The screen reuses the new-journal form. While editing, the heading says "Edit draft J-n", and "Cancel edit" puts the form back.

**Checked:** 6 rule tests (status and bank match; balanced; line count; the unbalanced message with both totals; bad lines; trailing zeros); the migration run twice on the scratch database; 3 logic tests and 4 screen tests (the draft loads into the form and saves the changes; an unbalanced draft is not sent and Cancel edit sends nothing; the server's refusal keeps the form; not offered for a posted journal or to someone who cannot manage); the bookkeeping front end suites (269 tests) pass; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build; the service against a database (replacing lines through the JPA mapping, the period move, the bank-match check, the audit entry); the endpoint; the screen in a browser; the separate-posting rule with an edited draft.

## 0519 — a client's whole month history in one list

**What changed.** An "All history" button above the months on the Periods tab lists every close and reopen across all of a client's months, newest first, each line saying which month it is about, who did it, when, and the reason given. It is the 0509 per-month history, seen across the whole client. Up to the latest 200.

- `GET /api/v1/bookkeeping/clients/{clientId}/period-events` (read, manage or admin). No migration.
- **Correction (added after 0519):** an earlier version of this note said the month endpoints did not check client assignments. That was wrong: `BkClientAccessConfig` already covers `/clients/{clientId}/...` and `/periods/{id}/...`. The service-level checks added here (`findAccessible`) are a second, harmless layer and change no behaviour.

**Things to know.**
- A line with no name shows "Someone" (a user who no longer exists).
- Only closes and reopens are history. Edits to journals and bank lines are in the audit trail, not here.

**Checked:** the query run on the scratch database on seeded events (three events across two months come back newest first with the month, the name where there is one, and the reason); 1 logic test and 2 screen tests (every event listed with its month and reason, then hidden; an empty list and a failed load say so); the bookkeeping front end suites (272 tests) pass; `tsc` shows no errors; Java syntax check. **Not run:** the Maven build; the endpoint; the new access checks with assignments switched on (and the work queue, which calls the month service, was not run against them); the screen in a browser.


## 0521 — a new journal can no longer be saved with a negative amount

**What changed.** Creating a journal (by hand, from a bank line, a split, opening balances or year end) now refuses a negative debit or credit and an amount with more than two decimals, the same rules draft editing (0518) already had. Before this, a line with a debit of -100 passed creation (it was only checked for "both" or "neither") and could produce a journal that balanced on paper but was wrong.

- `BkJournalEditRules.amountProblem` (pure) is called in `BkJournalService.createJournal`; refusal is the same `IllegalArgumentException` path as the existing line checks. No migration, no screen change.
- The internal callers (year-end closing, opening balances, bank reconcile and split) were read and send positive amounts (year-end negates before sending), so they should be unaffected.
- **Not changed:** existing journals already saved with negative lines are left alone; nothing here finds them.

**Checked:** 3 rule tests pass (positive and trailing-zero amounts pass; negatives refused; more than two decimals refused); syntax check of the service.
**Not run:** Maven build, the create endpoint against a database, the internal callers end to end.

## 0522 — a client can take back a file they sent by mistake

**What changed.** In the portal reply panel each sent file now has a Remove button. A client who attached the wrong document can remove it and send the right one, as long as the request is still open. Once the request is answered or closed the files are locked, because the practice may already be using them.

- `DELETE /api/v1/bookkeeping/portal/me/requests/{id}/files/{fileId}`. The request and the file must belong to the signed-in client; another client's ids look like "not found". No migration.
- The row is deleted first, then the stored bytes. If the stored bytes cannot be deleted the row is already gone and a warning is logged (an unreferenced blob is left, nothing is shown wrongly). The audit trail records `BK_CLIENT_REQUEST_FILE_REMOVED` with the file name and who removed it, so a removal is not invisible to the practice.
- `BkUploadRules.removeProblem` (pure).

**Not changed:** the practice cannot remove a client's file; there is no "undo" for a removal; the portal page still has no screen test (this button is untested on screen).

**Checked:** 7 upload rule tests pass (including the new one); syntax check of the service and controller; `tsc` clean for bookkeeping files; the existing portal tests still pass.
**Not run:** Maven build, the endpoint against a database or real storage, the portal in a browser.

## 0523 — with review switched on, an unreviewed reconciliation is a reason to stop and say why before closing a month

**What changed.** When the practice has switched on second-person review of reconciliations (0517), closing a month now treats a signed but unreviewed reconciliation like the other open items (unreconciled lines, drafts, unsigned bank accounts, unanswered queries): the close check names it ("1 reconciliation is not yet reviewed"), and closing needs the person to acknowledge it and give a note of at least 5 characters. It is a warning that can be overridden with a reason, not a hard stop, the same as the rest. With review off (the default) the count is always 0 and nothing changes.

- `BkPeriodRules.blockers` and `closeProblem` have overloads taking the unreviewed count; the old signatures still work and give the old answers.
- `CloseCheck` gains `unreviewedReconciliations`. The close audit entry records it. `BkPeriodService.unreviewedReconciliations` counts current (not superseded) signed reconciliations for the month with no review. No migration. The screen already shows the server's message; only the "has anything open" test was extended.

**Not changed:** it is not a hard block (a closer can still acknowledge and close); reviews are not counted for a month with no signed reconciliation (that is already the "unsigned" item).

**Checked:** 3 new rule tests and the 6 existing period rule tests pass; the count query's columns run on the scratch database (it returns 0 on an empty month; not seeded with real reconciliations); syntax check of the service; 272 front end tests pass and `tsc` is clean for bookkeeping files.
**Not run:** Maven build; the close check and close endpoints against a database with review on; the screen with the new field.

## 0524 — a warning for journals already saved with a negative amount

**What changed.** 0521 stops new journals being saved with a negative debit or credit, but any saved before that are still in the books. The Journals tab now shows a red notice when the client has any, naming up to 50 of them ("2 journals have a negative amount on a line (JE-00003, JE-00007). ... Reverse each one and enter the correct journal."). With none, nothing is shown.

- `GET /api/v1/bookkeeping/clients/{clientId}/journal-checks` (read, manage or admin; client access checked). Read-only: nothing is changed or fixed automatically. No migration.
- It looks at every journal that is not deleted, draft or posted. A posted one is corrected by reversing it (existing feature).

**Not changed:** it does not look at other possible data problems (for example lines with more than two decimals cannot exist because the column is numeric(15,2)); it does not block closing a month or posting.

**Checked:** the query run on the scratch database on two seeded journals (one with two negative lines, one clean): only the negative one came back, once; 2 screen tests (notice shown with the numbers; nothing shown when none); 274 front end tests pass; `tsc` clean for bookkeeping files; syntax check of the service and controller. Seeded rows removed afterwards.
**Not run:** Maven build; the endpoint against a database through the application.

## 0525 — build fix: first real compile of the patches (two errors)

The first Maven compile of the project (run by the owner, 2026-12-09) reported two errors. Both are fixed here.

- **`BkWorkService` (Bookkeeping).** Accepting a handover closes the month by calling `BkPeriodService.close`, which now takes a `CloseRequest` (since the month-close controls, BK-3/BK-4). The call still passed three arguments and did not compile. It now passes an acknowledged request with the note "Closed when the handover was accepted.", which keeps what the call did before (it closed the month without stopping for open items) and records a reason in the month history. **Decision for you:** if accepting a handover should instead stop when the month has open items (unreconciled lines, drafts, unanswered queries), say so and I will pass no acknowledgement; accepting would then fail with the usual "close anyway only after saying why" message.
- **`AuditEntityScopeController` (Internal Audit, not Bookkeeping).** The `tags` method returned `List<Tag>`, but `Tag` there meant the Swagger annotation (a single import beats the wildcard import of the service's own `Tag`). The return type is now written as `AuditEntityScopeService.Tag`. This file is outside the Bookkeeping module; I changed only that one type name.

**Checked:** syntax check of both files; the Bookkeeping call checked against the `close` signature with javac on the project sources.
**Not run:** the full Maven build again (not possible in my workspace); please re-run `mvn spring-boot:run` and send any further errors.

## 0566 — defaults adopted for D1–D4 and handover accept; client code no longer collides

**Defaults adopted (2026-12-09, "use recommended defaults"); no behaviour change from the code already built:**
- **D1** client books stay in Bookkeeping tables; no second statement or report engine.
- **D2** a sole bookkeeper may approve their own journal with a recorded reason (built, 0481 and 0517).
- **D3** VAT codes carry date-effective rates in a table, not reviewed by a tax practitioner. Not built yet.
- **D4** tier prices stay proposed and unapproved (built off, 0490/0491).
- **Accepting a handover** closes that month and records the note "Closed when the handover was accepted.", without stopping for open items (as in 0525). If you later want it to stop when the month has open items, that is a one-line change.

**What changed (the one code change).** Creating a client takes the next code (CLI-0001, CLI-0002, ...) and the database allows each code once per business. If the counter was behind the codes already in use, creating a client failed with the generic "This change conflicts with existing data" (409). It now skips codes already used by an active client of the business, up to 100 tries, then refuses with a clear message.

**Known limits.** This is the most likely cause of the 409 on creating a client, not a confirmed one: I could not see the response or the log. Other causes that give the same 409 are the client-file limit of the tier (only when enforcement is ON, which has its own message) and a different constraint on the client row. If it still happens, the server log has a line starting "Data integrity violation:" with the real reason; please send it.

**Checked:** syntax check of the two Java files.
**Not run:** Maven build, the endpoint.
