# Desk business rules

The exact behaviour of each Desk mechanism, in the order a ticket meets them. Most rules live in small pure classes in `desk/domain/model` (named in brackets) so they can be tested without a database. Where a rule depends on a company setting, the setting is named and [ADMIN-GUIDE.md](ADMIN-GUIDE.md) says where to change it.

## 1. Ticket types and operating profile [`DeskProfiles`]

A company runs Desk in one of two profiles. The profile decides which ticket types it can use.

| Profile | Types offered |
|---|---|
| `BUSINESS_HELPDESK` (default) | Incident, Service request, Enquiry, Complaint, Internal, Maintenance, Vendor query |
| `IT_ESM` | Incident, Service request, Enquiry, Access |

Problem, change and major incident are not ticket types; they are separate records (section 13). A type outside the profile is refused with `DESK_TYPE_NOT_ALLOWED`. If a company switches profile, old tickets keep their type; the type filter offers only types the current profile allows.

## 2. Channel and who can raise a ticket

- **Channel** is `HELPDESK` (customer-facing) or `INTERNAL` (staff to staff). It describes the request. **It grants no access by itself** (section 8).
- **Staff** create tickets with `DESK_MANAGE`.
- **Anyone** can submit through the public request form, a catalogue item, or by replying to an email. Public submissions are forced to: channel `HELPDESK`, priority `NORMAL`, no assignee, no customer link, not confidential. Text is trimmed; line breaks are removed from single-line fields; lengths and email format are checked (`PublicTicketIntake`).

## 3. Priority [`DeskPriorityMatrix`]

Impact and urgency each take LOW, MEDIUM or HIGH. Priority (LOW, NORMAL, HIGH, URGENT) follows from them.

**Built-in grid.** Rank LOW=1, MEDIUM=2, HIGH=3; score = impact + urgency.

| Score | 2 | 3 | 4 | 5 | 6 |
|---|---|---|---|---|---|
| Priority | LOW | LOW | NORMAL | HIGH | URGENT |

A company can override any of the nine cells (Settings). Cells it has not changed use the built-in rule.

**Override.** Staff may choose a priority that differs from the grid, but must write a reason (up to 500 characters). The ticket then shows "(set by hand)" with the reason. Without impact and urgency, priority is whatever staff choose (default NORMAL).

**Changing priority later** recalculates both SLA deadlines (section 5). Catalogue items carry their own impact and urgency, so a request raised from an item gets its priority from the grid.

## 4. Status lifecycle [`DeskStatusRules`]

Statuses: `OPEN`, `IN_PROGRESS`, `WAITING_ON_CUSTOMER`, `WAITING_ON_THIRD_PARTY`, `RESOLVED`, `CLOSED`.

| Action | Allowed from |
|---|---|
| `START` | OPEN, WAITING_ON_CUSTOMER, WAITING_ON_THIRD_PARTY |
| `WAIT_CUSTOMER` | OPEN, IN_PROGRESS, WAITING_ON_THIRD_PARTY |
| `WAIT_THIRD_PARTY` | OPEN, IN_PROGRESS, WAITING_ON_CUSTOMER |
| `RESOLVE` | OPEN, IN_PROGRESS, WAITING_ON_CUSTOMER, WAITING_ON_THIRD_PARTY |
| `CLOSE` | any status except CLOSED |
| `REOPEN` | RESOLVED, CLOSED |

Anything else is refused with 409 `DESK_INVALID_TRANSITION`. **A closed ticket is read-only:** no edits, no assignment, no customer reply to it (a customer reply starts a follow-up instead, section 6), no new files.

Other effects:
- Resolving stamps `resolved_at` and emails the requester (with rating links, section 12) if an address exists.
- A ticket waiting on approval (section 9) cannot be started or resolved.
- Every status change is audited and may trigger automation rules (section 14).

## 5. SLA clocks [`DeskBusinessTime`, `DeskSlaWarnings`]

**Two deadlines per ticket**, set when it is created from the company's SLA policy for that priority:
- *First response* (`first_response_due_at`): met by the first public staff reply.
- *Resolution* (`due_at`): met by resolving.

**Hours.** Policy hours come from `desk_sla_policies` (per priority). With no row for the priority, resolution defaults to 72 hours. The hours used and whether working time applied are copied onto the ticket, so later policy or calendar edits do not rewrite existing tickets.

**Two clock modes**, chosen per company in the Desk calendar and fixed per ticket at creation:
- *Around the clock* (default): deadline = creation + policy hours on the wall clock.
- *Working hours only*: deadline = creation + policy hours counted only inside the company's work days and hours, skipping listed holidays, in the calendar's time zone (daylight saving follows the zone). A ticket created while the switch was off keeps around-the-clock deadlines even if the switch is turned on later.

**Pause.** While a ticket is `WAITING_ON_CUSTOMER` (or `WAITING_ON_THIRD_PARTY`) the clock is paused (`paused_at`). When work resumes the deadline moves out by the time spent waiting (working time for working-hours tickets). Closing while paused leaves `paused_at` set. A pause is not rebased if the calendar's time zone or hours change meanwhile.

**Changing priority** recomputes both deadlines from creation using the new priority's hours, keeping time already added for pauses. The first-response deadline is left alone once the ticket has been answered; resolved and closed tickets are untouched; nothing happens if the new priority has no policy row.

**Breach sweep.** A scheduled job runs hourly (minute 0, Africa/Johannesburg) and flags tickets whose resolution deadline has passed (excluding paused ones) or whose first response is overdue. A first-response miss counts as an SLA breach on the dashboard. Flags can therefore be up to an hour late.

**Warnings (opt-in).** Up to 10 rules per company: when X% of the first-response or resolution time has been used, email the assigned agent (`ASSIGNEE`) or the company's contact address (`ADMIN`). If the target is the assignee but the ticket has no assignee, the company address is used, except for confidential tickets, which are never sent to it. With no rules nothing is sent. Each rule fires once per ticket per reopening cycle. Warnings and misses are recorded (first time only) and shown under the ticket's details. Confidential unassigned tickets send no warning to the shared inbox.

**Compliance figure.** "SLA met (30 days)" is the share of tickets resolved in the last 30 days at or before their deadline. It shows a dash when nothing was resolved. For working-hours tickets the percentage is measured on the clock face, so it is an estimate.

## 6. Customer replies, reopening and follow-ups [`DeskReopenRules`, `DeskFollowUps`]

A reply from the customer (portal or email) behaves as follows:

| Ticket is | Result |
|---|---|
| Open, in progress, waiting on a third party | Reply added; nothing else changes |
| Waiting on customer | Work resumes (`IN_PROGRESS`); the pause is added back to the deadline |
| Resolved, inside the reopen window | Reopens as `IN_PROGRESS`; recorded with the previous status and the causing reply; a system note says so; the agent (or team) is emailed once |
| Resolved, past the window (or window = 0) | A **follow-up ticket** is created, linked to the old one |
| Closed | A follow-up ticket as above; the old ticket stays closed |

**Follow-up** copies requester, category, type and impact/urgency (or priority), gets its own number and its own SLA, is unassigned, and carries a note pointing at the old ticket (and the old ticket a note pointing at it). It counts as a new ticket for usage.

**Reopen window:** 0 to 90 days, default 7 (Settings). **SLA on reopening:** `RESTART` (default; fresh resolution deadline from the moment of reopening, in working time if the ticket uses it) or `CONTINUE` (keeps the old deadline, which may already be past).

**Duplicate guard.** The same text on the same ticket within two minutes is ignored (no second comment, no second reopening). It compares exact text.

A staff member pressing "Reopen" is a plain status change to `OPEN`, not a customer reopening (it is not counted as one and clears the resolved time).

## 7. Numbering [`DeskTicketNumbers`]

New tickets are `PREFIX-YYYY-NNNNNN`, for example `HD-2026-000123`. The number comes from one atomic update on a per-company, per-year counter, so two tickets created together cannot share a number and a deleted ticket's number is never handed out again. The year is the company's local year. The prefix (2 to 6 capitals, default `HD`) changes only the numbers of *new* tickets; the reference is stored and never rewritten. Old `TKT-0001` numbers stay. Records use `PRB-`, `CHG-`, `MI-` with their own counters.

## 8. Who can see a ticket [`DeskVisibility`, `DeskVisibilitySql`]

`DESK_READ` opens the Desk screens but **no longer shows every ticket**. A person sees a ticket when:

| Ticket | Visible to |
|---|---|
| Ordinary (any channel, INTERNAL included) | holders of `DESK_VIEW_ALL`; the creator; the assignee; the named approver; members of the team it is assigned to |
| Confidential | the creator; the assignee; the named approver; people on its access list; holders of `DESK_CONFIDENTIAL`. `DESK_VIEW_ALL` and team membership do **not** open it |

A ticket you may not see answers 404 everywhere (open, edit, assign, status, notes, files, SLA history, suggestions, approvals). The list and the counts above it are filtered in the database query, so numbers match what the person can see. `DESK_VIEW_ALL` was given by migration V1051 to every role that already held `DESK_MANAGE` or `DESK_ADMIN`; roles holding only `DESK_READ` now see only their own, assigned, approver and team tickets. `DESK_CONFIDENTIAL` is given to nobody automatically.

Confidential tickets: cannot come from the public portal; may be marked at creation or later by the creator, the assignee or a `DESK_CONFIDENTIAL` holder, with a category (HR, payroll, legal, other) and up to 25 named people; every opening and file download is logged; they are never emailed to the shared company inbox; they cannot be linked to problem/change/incident records. Marking and lifting leave an audit entry and an internal note.

**Two copies of the rule.** The ticket list query (`DeskTicketRepository.findVisible`) and the summary/report SQL (`DeskVisibilitySql`) both state this rule. If it changes, change both; nothing checks that they agree.

## 9. Service catalogue and approvals [`DeskCatalogueForm`]

**Item.** Name, description, ticket type (default service request), impact, urgency, optional category, a form of up to 20 questions, "show on the customer page", and optionally one approver. Items are switched off, never deleted.

**Question types.** Short text, long text, number, date, choice list, yes/no; each required or optional. The same checks run in the browser and on the server (unknown questions, bad dates, numbers or choices are refused before any ticket exists).

**A request is an ordinary ticket:** type, impact, urgency and category come from the item; answers are written into the description as "Question: answer" lines. Everything downstream (queue, SLA, email, reports, automation) works unchanged. A very long form can exceed the 10,000-character description limit and is then refused.

**Approval.** If the item names an approver, the ticket shows "waiting for approval" and cannot be started or resolved (assigning does not start it). The named approver or a Desk administrator decides. A decline needs a reason and closes the ticket. Nobody can approve a request they raised. Each decision is a system comment, an audit entry (`DESK_APPROVAL_APPROVED` / `_REJECTED`) and an email to the requester if they gave an address. One approver per item; no multi-step, no delegation, no reminders or timeouts.

## 10. Attachments [`DeskAttachmentRules`]

Every file passes one gate before storage:

| Check | Rule |
|---|---|
| Size | Staff 10 MB, customer 5 MB |
| Count | 20 per ticket, 10 from the customer |
| Type | PDF, PNG, JPEG, Word, Excel only; the contents must match the name; programs and scripts are refused whatever they are called; text and CSV are not accepted |
| Name | Cleaned: no folders, control characters or leading dots; 150 characters |
| Malware scan | A file the scanner flags is always refused. If the scanner could not scan: kept and marked "Not scanned" by default; refused when `app.desk.attachments.scan-required=true` |

Downloads are forced to save (never opened in the browser), served with `nosniff` and a sandboxing content policy, and the type is decided from the bytes. A customer sees only files marked shared (their own uploads are shared automatically); asking for anything else looks like a missing file. Customers add files only through their private link and only while the ticket is open. A file is scanned once, on arrival.

## 11. Knowledge base [`DeskKbRules`]

**Status moves:** draft → published → archived (and back to draft). A draft cannot be archived without being published first. Publishing stamps the date. **Audience:** staff only, or customers can read. Customers see only published, customer-readable articles; anything else looks like it does not exist. Text is plain; nothing is rendered as HTML.

**Search** is plain word matching over the newest 500 articles: filler and very short words are dropped; a title match scores 5, a summary match 3, a body match 1; best first, newest on ties. **Suggestions** on a ticket are built from its subject and the start of the description; on the customer request form up to three appear as the customer types a subject (once it holds two words of four or more letters). Feedback ("Did this answer your question?") is anonymous and not de-duplicated, so counts are a guide, not a statistic. Each open counts a view.

## 12. Customer satisfaction (CSAT) [`DeskCsatRules`]

The "resolved" email shows links 1 to 5. A link opens the portal ticket page with that score ready to confirm; it saves nothing by itself, so email scanners cannot rate for a customer. Once resolved or closed, the portal page offers 1 to 5 and an optional comment (1,000 characters). One rating per ticket; the customer may change it. Staff see it on the ticket; people with `DESK_MANAGE` see a 30-day card (average, share rating 4 or 5, spread), limited to tickets they can see. A reopened ticket keeps its old rating until the customer rates again.

## 13. Problems, changes and major incidents [`DeskRecordRules`]

| Kind | Flow |
|---|---|
| Problem | New → Investigating → Known error (needs a workaround) or Resolved (needs root cause and resolution) → Closed. Resolved can go back to Investigating |
| Change | Draft → Submitted → Approved or Rejected; Approved → Scheduled → Implementing → Completed or Failed; Cancelled from Draft, Submitted, Rejected, Approved or Scheduled. Rejected returns to Draft or Cancelled |
| Major incident | Declared (severity SEV1 to SEV3) → Investigating → Identified or Monitoring → Resolved (needs resolution) → Closed (needs a review; a declared incident closed without ever being resolved needs a reason, for a false alarm) |

**Plans.** Problems: every plan. Changes: Enterprise. Major incidents: Business and Enterprise. Existing records can always be read and finished after a downgrade.

**Change approval.** A *standard* change (must be low risk) is approved when sent. *Normal* and *emergency* changes need a named approver, who is the only person who can approve or reject; the requester cannot be the approver; rejecting needs a reason. Sending needs an implementation plan, a back-out plan and a planned window (end after start); a high-risk change also needs a test plan. The plan is locked after sending (editable again if rejected). A change whose window overlaps another approved, scheduled or implementing change shows a warning (not a block).

**Links.** Up to 200 tickets per record by ticket number, only tickets the person can see; confidential tickets cannot be linked; hidden tickets are counted ("3 tickets (1 you cannot see)") but not shown. **Concurrency:** the second of two simultaneous edits is refused ("Someone else changed this record"). Resolving a problem does not resolve its tickets. The approver need only be an active user; if they lack `DESK_MANAGE` they cannot press Approve.

## 14. Automation [`DeskAutomationRules`]

A rule is *when* (ticket created, customer replied, status changed) + *if* (all set conditions match; blank means any: channel, type, priority, category, text in subject or description, and the new status for status changes) + *do* (up to 5 actions in order: assign to a person, put in a team, set category, set priority, add an internal note; each kind at most once except notes). Up to 50 rules per company; names to 100 characters, text to 100, notes to 2,000.

**Safety.** Rules run only after the ticket change has been saved, each in its own transaction, so a broken rule never blocks the ticket or other rules. They never touch confidential or closed tickets. What a rule does never starts another rule, so loops are impossible. Rules run as the person whose action triggered them, so an action can fail ("not found") if that person cannot see the ticket; the log shows Failed.

**Plan.** Creating or switching on a rule needs advanced automation (Business and Enterprise). After a downgrade, saved rules stop running; switching them off or deleting is always allowed. A customer reply that starts a follow-up fires "ticket created" on the new ticket, not "customer replied"; a reply that reopens fires "customer replied" but not "status changed". There are no time-based rules and no email actions. Runs are in the same thread after commit, with no queue or retry. The log shows Done, Partly done or Failed.

## 15. Plans, meters and caps [`DeskUsageRules`]

Tiers (STARTER, GROWTH, BUSINESS, ENTERPRISE) are set per company by a platform administrator. A company with no tier has no limits and every feature.

| Meter | Counted |
|---|---|
| Active agents | Active users holding `DESK_MANAGE` or `DESK_ADMIN` (live) |
| Tickets this month | Once, when the ticket is created, in the South African month; never given back; follow-ups count; no draft, spam or test marker exists, so nothing is excluded |
| File storage | Total size of stored ticket files, MB rounded up (live) |
| Knowledge articles | Articles not archived (optional) |
| Automation runs | Rule runs in the calendar month (UTC) |
| API calls | Defined, not counted (Desk has no API keys) |

Warnings appear at 80% and 90%. **Hard caps are off by default** (`handyflow.usage.desk-hard-cap.enabled=true`, optionally limited to named companies by `handyflow.usage.hard-cap.tenants`). When on, a cap refuses only a new staff-raised ticket or catalogue request (409 `DESK_TICKET_CAP_REACHED`) and a new file that would pass the storage limit (`DESK_STORAGE_CAP_REACHED`). It never blocks reading, replying, resolving or closing, and never deletes anything. **Tickets and files customers send are always accepted** (and counted). The tier limits in the database are **provisional placeholders**, not approved prices.

## 16. Reports [`DeskReportRules`]

Period: last 7, 30 or 90 days or custom, up to 366 days, not in the future; South African days. Every figure uses the caller's visibility rule, so two people can see different totals. All plans: created, resolved, open now, share resolved within SLA, late first responses, daily created/resolved, breakdowns by priority, type and status, open tickets by age (0-1, 2-7, 8-30, over 30 days). Enterprise only: average first response, average and median resolve time, average rating, per-category tickets and time (top 20), agent workload, and CSV download (max 5,000 rows; cells starting `=`, `+`, `-`, `@` get a leading apostrophe against spreadsheet formula injection). Agent workload groups by name, so two people with the same name merge.

## 17. Notifications sent by Desk

| Event | Who is emailed |
|---|---|
| Ticket assigned | The assignee |
| New ticket | The company's shared contact address (not for confidential tickets) |
| Customer reply | The assignee, or the shared address if unassigned (never for unassigned confidential tickets) |
| Staff public reply | The requester, with a reply-by-email address when email-in is configured |
| Ticket resolved | The requester, with rating links |
| Approval decision | The requester (catalogue) |
| SLA warning rule | The assignee or the company contact, as the rule says |
| Reopened by customer | The assignee or team, once |

All text is escaped before it enters an email; links use the configured `app.frontend.url`. There are no in-app notifications and no emails for major incidents or change approvals yet.
