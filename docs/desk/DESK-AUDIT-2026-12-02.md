# Desk module audit and phased plan (2026-12-02)

Scope: the existing Desk module against `desk.txt` (the Service Desk / Helpdesk / ESM product and implementation plan).
Method: read the backend (about 1,350 lines), migrations V36 and V145, security paths, entitlement paths and the one test. The frontend page (`DeskPage.tsx`, 710 lines) was searched for endpoints and routes only, not read line by line.
**Nothing here was compiled or run.** Per the plan, only clear safety defects were fixed (patch 0273, section 9); the rest waits for your review.

Status words: COMPLETE, PARTIAL, MISSING, BROKEN, UNKNOWN.

## 1. Executive assessment

Desk today is a small first-generation ticket tool: 4 tables in use, one controller, one service. It does the basics (create, assign, status, comments, an anonymous portal API, wall-clock SLA with a pause fix, an hourly breach sweep). It is a long way from the 18-engine platform in the plan: no queues, no catalogue, no attachments, no knowledge base, no problem/change management, no reporting, no business calendars, no automation.

It also had real safety defects, found by reading, not by running:

| # | Defect | Evidence | Fixed in 0273 |
|---|---|---|---|
| 1 | Anonymous portal caller could set priority, channel, assignee and customer link | `DeskService.createPublicTicket` passes the whole `CreateTicketRequest` to `createTicket` | Yes |
| 2 | An anonymous caller could name any user id as assignee, so staff-style emails (ticket subject, requester text) went to a user of another company | `notifyAssignee` looked up `users` by id only | Yes (tenant-checked) |
| 3 | Stored HTML injection: requester name, subject, customer reply and staff reply were pasted unescaped into emails | all `notify*` methods | Yes |
| 4 | Email links hardcoded to `https://app.handyflow.co.za` | same methods | Yes (uses `app.frontend.url`) |
| 5 | Any status action from any status (a CLOSED ticket could be resolved; RESOLVED could be started) | `updateStatus` switch with no guard | Yes |
| 6 | Ticket number = row count + 1: two tickets created together collide (the unique constraint turns the second into a 500) | `findMaxTicketSequence` is a `COUNT` | Yes (per-tenant lock, real max) |
| 7 | Public create swallowed every exception as "Company not found" (bad input looked like a missing company; the slug was echoed back) | `createPublicTicketBySlug` | Yes |
| 8 | No rate limit and no size limits on the three public endpoints | `RateLimitFilter` had no desk entry; DTOs had no `@Size` | Yes |
| 9 | Customer could reply to a CLOSED ticket | `addCustomerComment` | Yes (409) |
| 10 | No audit trail for create, assign, status, priority or SLA policy changes | no `AuditTrailFacade` in the module | Yes |
| 11 | Assignee, category and priority not validated (a bad priority hit the DB check and returned 500) | `createTicket`, `updateTicket`, `assignTicket` | Yes |
| 12 | Customer portal has no web page: emailed `/support/{token}` links and the ticket form have no frontend route | `App.tsx` has only `/desk/:section?` | Fixed in patch 0275 (section 13) |
| 13 | Admin incident inbox writes straight into `desk_tickets` / `desk_comments` with JDBC (cross-module) | `AdminService` lines 347-620 | No (Phase 1 design item) |
| 14 | `customerId` is stored without checking it belongs to the company | `createTicket` | No (needs the CRM/customer facade) |
| 15 | Attachments table exists (base64 in a TEXT column) but nothing uses it | V36, no endpoint | No |
| 16 | Changing priority does not recompute the SLA due date | `DeskTicket.updateDetails` | Fixed in patch 0277 (section 15) |
| 17 | Summary counts swallow all errors and return 0 | `countUrgentOpen`, `countByChannel` | No |
| 18 | V36 seeds the module and SLA rows for one pilot tenant only; permissions were inserted before the metadata columns existed (later fixed by V590) | V36, V590 | n/a |

## 2. Capability matrix (against the 16 areas in the plan)

| Area | Status | Evidence / gap |
|---|---|---|
| Ticket record (requester, subject, description, category, priority, status, assignee) | PARTIAL | `desk_tickets`; no ticket type, no impact/urgency/severity, no tags UI, no parent/child, no watchers |
| Ticket numbering | DONE (0282) | `HD-2026-000123`, atomic per-company-per-year counter, configurable prefix; older `TKT-0001` numbers kept |
| Lifecycle / workflow | PARTIAL | 6 statuses, 6 actions; guarded in 0273; no per-type workflow, no mandatory resolution fields, no resolution codes |
| Priority matrix | MISSING | one priority field (LOW/NORMAL/HIGH/URGENT); no matrix, no override record |
| SLA engine | PARTIAL | hours per priority, due date at creation, pause on waiting (V145), hourly sweep. Missing: business calendars, holidays, time zones, policy snapshot on the ticket, separate first-response and resolution clocks, warning/escalation records, SLA history |
| Queues, skills routing, assignment rules | MISSING | assignee only |
| Communication (public vs internal) | PARTIAL | comments have `is_internal`; portal view filters internal notes (checked). No email-in, no templates, no CC, no merge |
| Attachments | MISSING | table only |
| Service catalogue / requests / fulfilment | MISSING | |
| Customer portal | PARTIAL / BROKEN | API exists (3 endpoints); no web page; links in emails dead |
| Staff workspace | PARTIAL | `DeskPage.tsx` (UNKNOWN in detail): list, detail, create, actions, comment |
| Knowledge base | MISSING | |
| Problem / change / major incident | MISSING | |
| Automation / workflow engine | MISSING | |
| CSAT / surveys | MISSING | |
| Reporting and analytics | MISSING | one summary endpoint |
| Integrations (CRM, assets, fleet, projects, billing) | MISSING | only a loose `customer_id` |
| Security: permissions | PARTIAL | `DESK_READ/MANAGE/ADMIN` (V590 metadata present). No record-level visibility, no agent vs lead vs customer-contact split |
| Entitlement / tiers / meters | PARTIAL | module key `desk` in `ModuleEntitlementPaths`; no tiers or usage meters |
| Audit | MISSING before 0273, PARTIAL after | status, assign, priority, SLA policy, create |
| Domain events / webhooks | MISSING | |
| Tests | PARTIAL | 1 test class (7 tests, SLA pause) before 0273; 2 more classes added (about 17 tests) |

## 3. Ownership boundaries (to confirm)

Desk owns the request, conversation, SLA and fulfilment tracking. Other modules own the record: assets (Fleet, Facilities), customers (CRM), invoices (Billing), projects. Desk should hold a typed reference plus a snapshot of the label, never a copy of the record. Today the only reference is `customer_id`, unvalidated.

## 4. Ticket lifecycle (as built, and as guarded after 0273)

OPEN to IN_PROGRESS (START), WAITING_ON_CUSTOMER / WAITING_ON_THIRD_PARTY (WAIT_*), RESOLVED (RESOLVE), CLOSED (CLOSE), REOPEN from RESOLVED or CLOSED. Table in `DeskStatusRules`. The plan's per-type workflows, approval states and resolution codes are not built.

## 5. SLA architecture notes

Built: due date computed once from hours per priority (default 72h if no policy); `paused_at` pause with the due date pushed out on resume; breach sweep hourly excludes paused tickets.
Gaps against the plan: wall-clock only; no calendar; no snapshot (editing the policy later affects nothing already created, which is fine, but nothing records which policy applied); first response has no deadline of its own (the policy has `first_response_hours` but the ticket has only `due_at`); close while paused leaves `paused_at` set; priority change does not move the deadline; breach is a flag, with no history or warning stage.

## 6. Security and permission notes

- Controller uses `@PreAuthorize` on all authenticated endpoints; the three portal endpoints are public by design (`SecurityConfig`).
- Portal token is two UUIDs without dashes (about 244 bits): fine. Staff list responses include the token, so anyone with DESK_READ can open a customer's tracking page; acceptable, but note it.
- No record-level visibility: every DESK_READ user sees every ticket in the company, including INTERNAL channel.
- `fetchUserName` is not tenant-scoped (safe now that assignees are validated).
- File storage is not used by Desk. Malware scanning would be needed before attachments (the ClamAV scanner from patch 0270 can be reused).

## 7. Screens and UX gaps

One page with sections. Missing: portal pages (submit, track, reply), queue views, SLA indicators with time left, templates/macros, bulk actions, attachment upload, reports, admin screens for categories (create exists on the API), SLA and calendars.

## 8. Decisions needed from you

| ID | Decision | My recommendation |
|---|---|---|
| D1 | Build the customer portal web pages now? (the API exists; emails link to pages that do not exist) | Yes, first: three small pages |
| D2 | Which ticket types first? | Incident, service request, enquiry, complaint; add the rest later |
| D3 | SLA scope for Phase 2 | Business calendar per company (hours, holidays, time zone), separate first-response and resolution clocks, policy snapshot on the ticket |
| D4 | Ticket number format | `HD-2026-000123` as in the plan, or keep `TKT-0001`? Changing the format needs a decision on existing numbers |
| D5 | Who sees INTERNAL tickets? | A separate permission `DESK_INTERNAL` |
| D6 | Attachments storage | Use the existing document storage (database today) with the 0270 scanner |
| D7 | Entitlement tiers and meters | Needs your commercial input (R249/month today) |
| D8 | Admin incident inbox: keep writing to Desk tables directly, or move to a Desk facade? | Facade |
| D9 | Customer reply on a RESOLVED ticket: reopen automatically? | Yes (today it stays RESOLVED) |

## 9. Patch 0273 (what changed)

- `DeskStatusRules` (new): allowed actions per status. Refusals return 409 `DESK_INVALID_TRANSITION`.
- `PublicTicketIntake` (new): portal tickets are forced to HELPDESK, NORMAL, no assignee, no customer; text trimmed; line breaks removed from single-line fields; length and email checks (400 `DESK_INVALID_INPUT`).
- `DeskService`: email escaping, configurable links (`app.frontend.url`), tenant-checked assignee and category, validated priority/channel, per-tenant ticket numbering (advisory lock plus real max), closed-ticket rules (409 `DESK_TICKET_CLOSED`), SLA policy validation, audit calls, company-not-found no longer hides other errors.
- `CreateTicketRequest`, `DeskAddCommentRequest`: size limits.
- `RateLimitFilter`: portal submit 20/hour, reply 30/hour, track 120/10 min per address.
- `package-info.java`: Desk may now depend on `audittrail`.
- No migrations. Behaviour changes to know about: invalid status actions now fail instead of silently working; closed tickets cannot be edited, assigned or replied to by customers; anonymous tickets are always NORMAL priority (staff change it after triage).

Not verified: whether the existing frontend relies on any of the now-refused transitions; Mockito varargs matching in the new service test; the SQL in `nextTicketNumber` (PostgreSQL `pg_advisory_xact_lock`, `SUBSTRING ... FROM 5`).

## 10. Phased roadmap (follows the plan, sized for review)

| Phase | Content | Needs |
|---|---|---|
| 0 | This audit; patch 0273 | done pending review |
| 1 Foundation | Portal pages (D1); attachments with scanning; ticket types and impact/urgency/priority matrix; configurable numbering; record-level visibility; Desk facade for the admin inbox; audit and events | D1, D2, D4, D5, D6, D8 |
| 2 SLA, queues, catalogue | Business calendars; two clocks; snapshot; warning and breach history; queues and skills routing; service catalogue and request forms; simple rules (no scripts) | D3 |
| 3 Portals, communication, knowledge | Email-in and templates; knowledge base with review; CSAT | |
| 4 Problem, change, major incident, integrations | Links to Fleet, Facilities, CRM, Billing | |
| 5 Analytics and AI | Reports, dashboards; AI only after your decision | |

## 11. Acceptance tests (from the plan, status)

Covered by 0273 unit tests: portal cannot set priority/assignee; closed ticket rules; transitions; escaping; tenant-checked assignee; bad slug vs bad input; audit on status change.
Still to write with the phases: concurrent ticket creation (needs a database), SLA across DST and time zones, malicious uploads, duplicate webhooks, record-level visibility, calendar pauses.

## 12. Design direction received (2026-12-02) and Phase 1a

You sent reference screens (service-catalogue, ticket-workspace, queue, SLA, workflow and dashboard layouts from other products, plus the HandyFlow Desk mock-ups) and this direction: two operating profiles, and integration with HR, Fleet, Facilities, Security, Supply Chain and CRM instead of copying their records. I have taken that as the target. You did not answer D1 to D9, so I used my recommendations where work could not wait and marked them as assumptions.

**Two operating profiles (built in patch 0274).** `BUSINESS_HELPDESK` (default) and `IT_ESM`. Each offers a set of ticket types: both offer incident, service request and enquiry; the business helpdesk adds complaint, internal, maintenance and vendor query; IT/ESM adds access. Problem, change and major incident are separate records in Phase 4, not ticket types. A company picks its profile in settings; it changes which types and (later) which screens, catalogue items and report sets it sees.

**Screen inventory against the mock-ups**

| Screen | Mock-up | Backend today | Status |
|---|---|---|---|
| Desk dashboard (volumes, SLA %, resolution time, CSAT, priority mix, recent activity) | yes | one summary endpoint, no SLA % or CSAT | PARTIAL |
| All tickets / agent inbox (search, queue, priority, status, assignee, SLA due) | yes | list with 3 filters, no search | PARTIAL |
| Ticket workspace (customer, conversation, attachments, related, SLA bar, activity) | yes | comments and detail; no attachments, relations, activity feed, SLA timeline | PARTIAL |
| Service catalogue, request forms, approvals | yes | none | MISSING (Phase 2) |
| Knowledge base | yes | none | MISSING (Phase 3) |
| SLA and escalations (policies, calendars, escalation rules) | yes | policy hours per priority only | PARTIAL (Phase 2) |
| Workflow automation builder | yes | none | MISSING (Phase 2, simple rules, no scripts) |
| Problem and change, major incident centre | yes | none | MISSING (Phase 4) |
| Customer portal | yes | API only, no pages | BROKEN (D1) |
| Reports and analytics | yes | none | MISSING |
| Mobile ticket list and detail | yes | API works; no mobile screens | MISSING |

Mock-up points I would not copy blindly: AI action recommendations and agent burnout scoring (the plan defers AI to Phase 5 and scoring individual staff for burnout needs a policy decision); cost-per-ticket (needs cost data Desk does not hold).

**Patch 0274, Phase 1a (backend only)**
- V1044: `desk_settings`, ticket type, impact, urgency and override columns on tickets, `desk_priority_matrix`.
- Impact and urgency set the priority through the matrix (built-in 3x3 grid, any cell changeable per company). A different priority needs a written reason, recorded on the ticket.
- Endpoints: `GET/PUT /settings`, `GET/PUT /priority-matrix`, `POST /tickets/{id}/classify`. Create accepts `ticketType`, `impact`, `urgency`, `priorityOverrideReason`. Types outside the company's profile are refused.
- Not in 0274: screens for any of this, SLA recompute when priority changes (gap 16), the portal pages, attachments.

## 13. Patch 0275: customer portal pages (D1)

Public pages, no login, using the existing portal API:
- `/support/new/:tenantSlug`: submit a request (name, email or phone, subject, description). Checks mirror the server rules. Shows the reference and a tracking link on success.
- `/support/:token`: the link already used in ticket emails and by the staff "copy link" button. Shows status in plain words, the public conversation (internal notes never reach it), and a reply box; closed tickets show a message instead of the box.
- All text is shown as plain text, never HTML. Rate-limit and closed-ticket errors give readable messages.
- Files: `DeskPortalShell.tsx`, `DeskPortalSubmitPage.tsx`, `DeskPortalTrackPage.tsx`, `portal.logic.ts` (+ 7 unit tests), two routes in `App.tsx`.
- Checked here: the 7 unit tests pass and the TypeScript check shows no errors in these files (it does show two existing unused-variable errors in `fuel/TanksTab.tsx`). The pages were not opened in a browser.
- The staff screen for the submit link arrives in patch 0276 (section 14).

## 14. Patch 0276: staff screens for profile, type, impact/urgency

- **New ticket form:** Type (only the types the company's profile offers), Impact, Urgency. When both are set, Priority follows the company's grid; choosing a different priority shows a required "Why not X?" box. The same rules the server enforces are checked first (`desk.logic.ts`).
- **Ticket details:** shows type, impact, urgency, and "(set by hand)" with the reason when the priority was overridden.
- **Desk > Settings** (needs `DESK_ADMIN`): choose the operating profile, edit the 3x3 priority grid, and copy the customer portal address. The settings endpoint now also returns `portalSlug`.
- Checked here: 12 Desk unit tests pass; TypeScript shows no errors in these files (two existing errors remain in `fuel/TanksTab.tsx`). `SectionedModulePage.test.tsx` fails with "document is not defined" with and without this patch, so it is an environment issue in how I ran it, not caused by this change. Not opened in a browser. The Java side of 0273 to 0276 has not been compiled.
- Still open: SLA deadline does not move when priority changes; the ticket list does not yet show or filter by type; no screen for categories.

## 15. Patch 0277: business-hours SLA (Phase 2a)

**What it does**
- **Company calendar:** working hours, working days, time zone, public holidays, and an on/off switch ("count working hours only"). Default is off, so existing companies see no change until an admin turns it on. Endpoints `GET/PUT /calendar`; editor in Desk > Settings.
- **Working-time arithmetic** (`DeskBusinessTime`, pure): add working time to a moment, and measure working time between two moments, in the company's time zone, skipping weekends and holidays. Daylight-saving is handled by the zone.
- **Two clocks:** each new ticket gets a first-response deadline and a resolution deadline from the SLA policy. Before this, only a resolution deadline existed although the policy already held first-response hours.
- **Policy snapshot on the ticket:** hours used and whether working time applied are stored on the ticket (V1045), so later calendar or policy edits do not rewrite history.
- **Pause:** a working-time ticket that waits on the customer or a third party has its resolution deadline pushed out by the working time it spent waiting (wall-clock tickets work as before).
- **Priority change moves the deadlines (gap 16):** recalculated from the ticket's creation with the new policy hours, keeping time already added for pauses. First-response deadline is left alone once the ticket has been answered. Resolved and closed tickets are not touched.
- **Breach sweep:** also flags tickets whose first response is overdue (counts as an SLA breach on the dashboard). The sweep runs hourly, so flags can be up to an hour late.
- **Ticket details** show the first-response deadline and which clock applies.

**Checked here:** the calculator, priority grid and status rules were compiled with `javac` on their own and 21 hand-worked cases pass (weekends, holidays, after-hours starts, exact end of day, 24 working hours across days, round trip, London clock change). All 16 Desk frontend tests pass and TypeScript shows no errors in these files (two existing errors remain in `fuel/TanksTab.tsx`). Spring code (service, controller, entities, SQL) could not be compiled here because Maven Central is not reachable from this workspace; the new Mockito tests have not been run.

**Known limits**
- Changing the calendar's time zone or hours does not rebase tickets already in a pause.
- A ticket created while working hours are off keeps around-the-clock deadlines even if the switch is turned on later.
- Priority changes recalculate deadlines only when the new priority has a policy row.
- No warning stage before a breach, no escalation records or breach history, and no per-customer or per-category policies yet (Phase 2b).
- The dashboard still shows no SLA percentage.

## 16. Patch 0278: SLA warnings, history and compliance (Phase 2b)

- **Warning rules (opt-in):** a company can add up to 10 rules, each saying "when X% of the first-response or resolution time is used, email the assigned agent or the company contact" (V1046). With no rules nothing is sent. Each rule fires once per ticket.
- **SLA history:** warnings and missed deadlines are recorded per ticket (first time only, so a re-run of the sweep does not duplicate them) and shown under the ticket's details.
- **Dashboard:** a new "SLA met (30 days)" figure: tickets resolved in the last 30 days at or before their deadline, as a percentage. It shows a dash when nothing was resolved.
- **Audit:** rule changes are recorded as `DESK_ESCALATION_RULES_CHANGED`.

**Checked here:** `DeskSlaWarnings` was compiled with `javac` and its cases pass. Desk frontend tests pass. Spring code (service, controller, SQL) could not be compiled or run here, so the new Mockito tests have not been run.

**Known limits**
- The percentage used is measured on the clock face, so for working-hours tickets it is an estimate.
- The sweep runs hourly, so a warning can arrive up to an hour late.
- Warnings go by email only; no in-app notice yet. Escalation is a warning, not an automatic reassignment.
- No per-customer or per-category SLA policies yet.

## 17. Patch 0279: service catalogue and approvals (Phase 3a)

- **Catalogue items (V1047):** each item has a name, description, ticket type (default service request), impact and urgency (so the priority grid sets the priority), an optional category, a small form of up to 20 questions, and whether it shows on the customer page. Items are retired by switching them off, never deleted, so old requests keep their meaning.
- **Form questions:** short text, long text, number, date, choice list, yes/no; required or optional. The same checks run in the browser and on the server, for staff and for the anonymous portal. Unknown questions, bad dates, numbers or choices are refused before any ticket exists.
- **A request is an ordinary ticket:** type, impact, urgency and category come from the item; the answers are written into the description as "Question: answer" lines. The queue, SLA clocks (including working hours and warnings), emails and reports all work unchanged.
- **Approval:** an item can name one approver. The ticket then shows "waiting for approval", cannot be started or resolved (and assigning it does not start it) until the approver or a Desk administrator decides. A decline needs a reason and closes the ticket. Nobody can approve a request they raised themselves. Each decision is a system comment, an audit entry (`DESK_APPROVAL_APPROVED` / `DESK_APPROVAL_REJECTED`), and an email to the requester when they gave an address.
- **Screens:** Desk now has a Service group: Service catalogue (everyone with Desk read access sees it; Desk administrators edit; Desk managers can raise a request for someone) and Approvals (my queue; administrators see all). The ticket's Details tab shows the approval state and the approve/decline box. Customers get `/support/catalogue/<company>`, listing only items marked for the customer page, with no approver or internal settings shown. A customer who submits gets only a reference and a tracking link.
- **Limits and protection:** portal requests are limited to 20 an hour and the listing to 120 per ten minutes per address; contact details and length checks are the same as an ordinary portal ticket.

**Checked here:** the form rules (`DeskCatalogueForm`) were compiled with `javac` and 20 cases pass; the new Java files have no syntax errors (the rest could not be compiled because Maven Central is not reachable from this workspace, so the Spring service, controller, SQL and the new Mockito tests have not been run). Desk frontend tests pass.

**Known limits**
- One approver per item; no multi-step or "any of these people" approval, no delegation while away, no approval timeouts or reminders.
- A very long form (many long-text answers) can exceed the 10 000-character ticket description limit and is then refused with "Description is too long".
- Attachments, per-item SLA policies, and linking a request to a customer record are not in this patch.
- Emailed staff links to a single ticket (`/desk/tickets/<id>`) have no matching page yet; the approval email links to the Approvals screen instead.
- If the company's Desk profile later stops offering an item's ticket type, requests for that item are refused until the item is edited.

## 18. Patch 0280: ticket attachments (Phase 3b)

- **Before:** the attachments table from the original Desk migration existed but nothing in the code used it, and it was built to hold base64 text. Customers and staff could not attach anything.
- **Now (V1048):** files go to the platform file store; the row keeps the storage key, a SHA-256 checksum, the scan result, who uploaded it (staff or customer) and whether the customer may see it.
- **Every file passes one gate** before anything is stored: size limit (staff 10 MB, customer 5 MB), file count limit (20 per ticket, 10 from the customer), a check that the contents match the name (PDF, PNG, JPEG, Word, Excel only; programs and scripts are refused whatever they are called), then the platform malware scanner. A file the scanner flags is always refused. With `app.desk.attachments.scan-required=true`, a file that could not be scanned is refused too; by default it is kept and marked "Not scanned". No scanner is configured by default (`documents.scan.provider=clamav` switches the existing ClamAV scanner on).
- **Names and downloads:** file names are cleaned (no folders, control characters or leading dots, 150 characters). The type served is decided from the bytes, never from the browser's claim. Downloads are forced to save, not open, with `nosniff` and a sandboxing content policy.
- **Customer privacy:** a customer sees only files marked shared (their own uploads are shared automatically). Asking for an unshared file, or one on someone else's ticket, looks the same as asking for a file that does not exist. Customers can add files only through their ticket's private link, and not once it is closed.
- **Staff:** new Files tab on the ticket: attach (with "let the customer see it"), download, share or hide, remove. Adding, sharing changes and removals are audited. Each upload adds a line to the ticket thread (internal when the file is not shared).
- **Limits on abuse:** the customer attachment path is rate limited (60 an hour per address, shared with listing) and capped per ticket.

**Checked here:** the upload rules (`DeskAttachmentRules`) were compiled with `javac` and 25 cases pass (path tricks, long names, a program renamed `.pdf`, a PNG named `.pdf`, size limits, content types). The new Java files have no syntax errors. The service, controller, SQL and Mockito tests could not be compiled or run here because Maven Central is not reachable. Desk frontend tests pass.

**Known limits**
- Files are stored through the default file-store implementation (database or local disk); moving to an object store is a platform change, not a Desk one.
- Text and CSV files are not accepted (they cannot be told apart from scripts reliably); PDF, image, Word and Excel only.
- A file is scanned once, on arrival. Nothing rescans stored files when signatures update.
- Removing a file deletes it for good; there is no recycle bin.
- Attachments on individual comments are not separate: files belong to the ticket.

## 19. Patch 0281: knowledge base (Phase 3c)

- **Articles (V1049):** a title, short summary, plain-text body, and an audience: staff only, or customers can read. An article starts as a draft; publish, archive and return-to-draft are the only moves (a draft cannot be archived without being published first). Publishing stamps the date. Creating, changing and every status move are audited.
- **Customers see only published, customer-readable articles.** A draft, archived or staff-only article looks to a customer exactly like one that does not exist, for reading and for feedback. The customer view leaves out author, counts and status.
- **Search:** plain word matching: filler words and very short words are dropped, a title match counts 5, a summary match 3, a body match 1; best first, newest on ties. It needs no database extension and reads at most the newest 500 articles of a company.
- **For staff:** a Knowledge base section (search, status filter, editor, publish/archive buttons, helpfulness shown), and a "Suggested articles" strip above the reply box on every open ticket, built from the ticket's subject and the start of its description. Clicking a suggestion adds its title to the reply, with the customer link when the article is customer-readable.
- **For customers:** `/support/kb/<company>` to search and browse, an article page with "Did this answer your question?", and on the "log a request" form up to three matching articles appear while they type a subject (not before the subject has two words of four or more letters).
- **Protection:** article reads and searches are rate limited per address (240 per ten minutes); feedback 30 an hour. Article text is stored and shown as plain text, never as HTML.

**Checked here:** the article rules and search scoring (`DeskKbRules`) were compiled with `javac` and 26 cases pass. The new Java files have no syntax errors. The service, controller, SQL and Mockito tests could not be compiled or run (Maven Central is not reachable from this workspace). Desk frontend tests pass.

**Known limits**
- Feedback is anonymous and not de-duplicated: a determined person can inflate the counts within the rate limit. Counts are a guide, not a statistic.
- Articles are plain text: no formatting, images or attachments yet. No categories screen, article versions or review dates.
- Viewing an article counts a view each time it is opened, including by staff-written links shared widely.
- Suggestions use words, not meaning, so a ticket worded very differently from the article will not match.

## 20. Decisions taken (2026-12-02) and build order

Decision D6 (where attachments are stored) is still open; the 0280 behaviour (existing document storage plus the scanner) stays until it is answered.

| ID | Decision | Rules that bind the build | Patch |
|---|---|---|---|
| D4 | Ticket numbers become `HD-2026-000123` | Old `TKT-0001` numbers are never renumbered. New numbers come from a concurrency-safe counter, never `MAX + 1`. Unique within a company, never reused. The database id stays separate from the shown reference. Prefix is configurable, default `HD`. The reference is stored permanently. | 0282 |
| D5 | INTERNAL tickets: restricted access | INTERNAL is a channel, not a permission to see everything. Creator sees own tickets; assigned agent sees assigned; assigned team sees authorised queues; Desk Manager sees all in authorised Desk environments; Desk Administrator by granted permission; Tenant Owner by explicit administrative permission; ordinary employees only what they are authorised for; HandyFlow support only through the separate admin inbox, with audited access. Internal notes are always staff-only; customer-facing users never get internal notes or attachments. Record-level restriction for sensitive HR, payroll, legal and other confidential tickets. | 0283 (needs a teams/queues model) |
| D7 | Entitlements and meters | Use the shared platform entitlement architecture; no separate billing engine. Tiers Starter, Growth, Business, Enterprise. Meters: active agents, monthly tickets, attachment storage, automation executions, API usage, optional knowledge articles. No charge per status change, message or internal note; a ticket counts once at creation, not on updates; drafts do not count as issued; whether spam, test and deleted tickets count must be defined before building. Usage visible, warnings before limits, enforced through the shared entitlement services, existing records kept on expiry or downgrade. Major incident, advanced automation, change management and enterprise reporting are tier features, subject to final pricing approval. | 0284 |
| D8 | Admin inbox | A separate HandyFlow platform-admin facade, not mixed into a company's Desk inbox. Cross-tenant INTERNAL ticket monitoring, assignment to HandyFlow support staff, internal conversations, escalation and resolution, tenant context, search by company, priority, status and age, audit history of every platform-staff action. Only authorised platform support roles; cross-tenant access explicitly authorised and logged; no implied access to unrelated company records; sensitive attachments need explicit permission and access logging. | 0285 |
| D9 | A customer reply reopens a ticket | Waiting on customer becomes In progress; Resolved reopens as In progress; Closed creates a linked follow-up; In progress is unchanged. Record the previous status and the reason, keep the history, notify the agent or team, recalculate the SLA by a configured policy, treat the reply as the reopening event, ignore a repeated delivery of the same reply. Configurable window, 7 calendar days to start; past it, create a linked follow-up instead of silently reopening. | 0282 |

## 21. Patch 0282 (what changed)

**Ticket numbers (D4)**
- New tickets are numbered `PREFIX-YYYY-NNNNNN`, for example `HD-2026-000123`. The number is taken with one atomic database statement on a counter row per company and year (`desk_ticket_counters`), so two tickets created at the same moment cannot share a number. The counter does not depend on the tickets table, so a deleted ticket's number is never handed out again. The year is the company's own local year (its Desk time zone, South African time if none is set).
- The company's prefix (2 to 6 letters, default `HD`) is set in Desk, Settings. Changing it affects new tickets only; the reference is stored on the ticket and never rewritten.
- Existing `TKT-0001` style numbers are untouched. The old and new formats sit side by side; the unique constraint on (company, number) still protects both.
- Numbers can have gaps: if creating a ticket fails after the number was taken, the whole transaction rolls back, including the counter, so in practice there are none; a gap is only possible if the database itself is restored from a backup.

**Reopening (D9)** - what a customer reply on the portal now does:

| Ticket is | Result |
|---|---|
| Open, in progress, waiting on a third party | The reply is added; nothing else changes |
| Waiting on customer | Work resumes (In progress); the pause is added back to the deadline as before |
| Resolved, within the window | Reopens as In progress; the reopening is recorded with the previous status, resolution time and the reply that caused it; a system note says so; the assigned agent (or team) gets one email that says it was reopened |
| Resolved, past the window (or window set to 0) | A new follow-up ticket is created, linked to the old one; the old ticket stays Resolved |
| Closed | A follow-up ticket as above; the old ticket stays Closed |

- The follow-up copies the requester, category, type and impact/urgency (or priority) of the old ticket, starts with its own number and its own SLA, is not assigned, and has a note pointing at the old ticket; the old ticket gets a note pointing at the new one. The customer sees a link to the follow-up on the page after replying. The team is told about it as for any new ticket; an assigned agent on the old ticket is told as well.
- SLA on reopening is a company setting: **Restart** (default) gives a fresh resolution deadline from the moment of reopening, measured with the company's working hours; **Continue** keeps the original deadline, which may already be past. Warning emails (patch 0278) are tracked per reopening, so a reopened ticket can warn again.
- A repeated delivery of the same reply (same ticket, same text, within two minutes) is ignored, so it cannot reopen twice or add two comments. For a follow-up, the same repeat returns the follow-up that already exists.
- Staff see "Reopened n times" and "Follow-up to ..." on the ticket details. The customer portal no longer shows "closed, submit a new request": a reply to a closed request starts the follow-up for them. Files can still be added only to open tickets.
- Settings (Desk, Settings): prefix, reopening window (0 to 90 days) and the SLA policy, with a preview of the number. Changes are audited.

**Checked here:** `DeskTicketNumbers` (14 checks), `DeskReopenRules` (16) and `DeskFollowUps` (7) were compiled and run with `javac`; the frontend logic tests pass (38 Desk tests). The service, controller, migration SQL and the new Mockito tests were not compiled or run (Maven Central is not reachable from this workspace).

**Known limits**
- A staff member moving a ticket back to Open by hand ("Reopen" button) is unchanged and does not count as a customer reopening.
- Replies by email are not wired to this yet (only the portal reply endpoint is); the rule and the duplicate guard are in the service ready for it.
- The two-minute duplicate guard compares exact text, so a customer who edits one word and sends again is treated as a new reply.
- The reopening rule uses the resolution time held on the ticket; a ticket resolved before this patch and reopened by staff keeps its original history.

## 22. Patch 0283 (what changed): who can see which ticket (D5)

**Fix to 0282 included.** 0282 removed `DeskStatusRules.acceptsCustomerReply`, but the attachment service still called it, so 0282 would not compile. The attachment check now uses `isEditable` (same meaning: not closed). Apply 0283 together with 0282.

**The rule.** Visibility no longer comes from having `DESK_READ`. A person sees a ticket when:

| Ticket | Who sees it |
|---|---|
| Ordinary (any channel, INTERNAL included) | People with `DESK_VIEW_ALL`; the person who created it; the assigned agent; the named approver; members of the team it is assigned to |
| Confidential (HR, payroll, legal, other) | The creator, the assigned agent, the named approver, the people on its access list, and holders of `DESK_CONFIDENTIAL`. `DESK_VIEW_ALL` and team membership do **not** open it |

- INTERNAL is only a channel. It gives nobody access by itself (the rule has no channel input).
- A ticket you may not see answers "not found" (404), the same as a ticket that does not exist, on every staff route: open, edit, assign, status, notes, classify, files (list, add, download, share, remove), SLA history, article suggestions and approval decisions.
- The ticket list is filtered in the database query, so paging and counts of the list are right for the person asking.
- A support session that has no user identity (admin impersonation) sees only what its permissions allow: ordinary tickets with `DESK_VIEW_ALL`, never confidential ones. HandyFlow support reaches tenant tickets through the platform admin inbox (patch 0285), not here.

**New permissions (migration V1051).**
- `DESK_VIEW_ALL` is given to every role that already holds `DESK_MANAGE` or `DESK_ADMIN` (and to the starting-role definitions that have them), so managers and administrators lose nothing. **Roles that only hold `DESK_READ` now see only their own, assigned, approver and team tickets.** That is the intended change and the one thing to check with your users before release.
- `DESK_CONFIDENTIAL` is given to nobody automatically. Give it deliberately (for example to the HR lead).

**Teams (queues).** Desk, Teams (DESK_ADMIN): create a team, switch it on or off, choose its members. On a ticket's new Access tab, staff with `DESK_MANAGE` put the ticket in a team (or take it out). Members then see it. The old behaviour of "everyone sees everything" is replaced by this.

**Confidential tickets.** On the Access tab a person who raised or holds the ticket, or who has `DESK_CONFIDENTIAL`, can mark it confidential with a category and name up to 25 other people who may see it, or lift the marking. Nobody else can change it. Every change is audited and leaves an internal note on the ticket. Opening a confidential ticket or downloading one of its files is written to an access log; holders of `DESK_CONFIDENTIAL` can read that log on the ticket.
- Confidential tickets are never emailed to the shared company inbox: an unassigned confidential ticket's customer-reply alert and SLA warning are not sent (an assigned agent still gets them).
- Internal notes and unshared files were already never sent to the customer portal; that is unchanged.

**Checked here:** `DeskVisibility` (28 cases) was compiled and run with `javac`; the frontend logic tests pass. The service, controller, repository query, migration SQL and the Mockito tests (`DeskAccessTest`, `DeskVisibilityTest`) were not compiled or run here (Maven Central is not reachable); all new Java files were checked for syntax errors only.

**Known limits**
- The Desk summary counts (open, urgent, SLA breaches and so on) still count every ticket in the company. They show numbers only, not tickets, but a person who cannot see a confidential ticket still sees it counted.
- The shared company email address still receives the "new ticket" notice for ordinary tickets. Only confidential ones are held back (a ticket is marked after it is created, so a ticket cannot be confidential at the moment of the first notice).
- Staff cannot yet choose confidential when creating a ticket, only afterwards on the Access tab.
- Department or "Desk environment" scoping for managers is not built: `DESK_VIEW_ALL` is company-wide. Teams cover queue-level access only.

## 23. Patch 0284 (what changed): Desk tiers and usage meters (D7)

**Built on the shared structure that already exists, not a new billing engine.** The platform already has: the four tiers on each company (`tenants.usage_tier`: Starter, Growth, Business, Enterprise, set by a platform administrator), an append-only `usage_events` table, versioned `usage_limits`, and the staged hard-cap pattern used for invoices and quotes. Desk adds its own metrics and caps to those. A company with no tier assigned has no limits and every feature, exactly as for invoices today. Desk tiers are also listed in the module tier book (`module_tiers`) so a price can be attached later; no prices are seeded and per-module tier subscriptions are not used to decide Desk limits yet.

**Meters** (Desk, Settings, "Plan and usage", and a warning strip above the ticket list at 80% and 90%):

| Meter | How it is counted |
|---|---|
| Active agents | Active users who hold `DESK_MANAGE` or `DESK_ADMIN` (measured live) |
| Tickets this month | Once per ticket, when it is created (database trigger into `usage_events`) |
| Ticket file storage | Total size of stored ticket files, in MB rounded up (measured live) |
| Knowledge articles | Articles that are not archived (optional meter) |
| Automation runs, API calls | Defined and shown as "not counted yet": Desk has no automation engine or API keys, so there is nothing to count |

**The counting rule you asked me to define.** A ticket counts once, at creation, in the South African month it was created. Status changes, replies, internal notes, edits and reopening never count. A follow-up ticket (0282) is a new ticket and does count. A deleted, merged or later-closed ticket does not give its count back, because the usage table cannot be edited. Desk has no draft, spam or test marker, so nothing is excluded. If you want spam or test tickets excluded, that needs a marker on the ticket first. Please confirm or change this rule.

**Enforcement.** Off by default. Switch on with `handyflow.usage.desk-hard-cap.enabled=true`; the existing `handyflow.usage.hard-cap.tenants` list limits it to named companies first. When on, it refuses only a new ticket by staff or a new staff-raised catalogue request (409 `DESK_TICKET_CAP_REACHED`) and a new file that would pass the storage limit (409 `DESK_STORAGE_CAP_REACHED`). It never blocks reading, replying, updating, resolving or closing, and never removes anything, so records survive a downgrade or expiry. **Tickets and files that customers send through the portal are always accepted** (and counted), so a company at its limit never loses a customer request; they simply go over and see the warning. Agents are reported but not enforced (that would belong in user management).

**Tier features.** `tier_features` records which tier carries major incident management, advanced automation, change management and enterprise reporting, and `requireFeature` is ready for those screens to call. None of the four exists yet, so nothing is switched off today.

**Placeholder numbers: needs your approval.** You have not given Desk limits or prices, so I seeded **provisional placeholders** (marked provisional, not enforced) only so warnings can be seen and tested:

| | Starter | Growth | Business | Enterprise |
|---|---|---|---|---|
| Agents | 3 | 10 | 30 | negotiated |
| Tickets / month | 200 | 1,000 | 5,000 | negotiated |
| Storage (MB) | 1,024 | 5,120 | 20,480 | negotiated |
| Knowledge articles | 50 | 250 | 1,000 | negotiated |

Features: major incident and advanced automation from Business up; change management and enterprise reporting for Enterprise only. These are not recommendations, just stand-ins. Real values go in as a new `usage_limits` version when approved.

**Checked here:** `DeskUsageRules` was compiled and run with `javac` (12 checks); the frontend usage-word tests pass. The service, controller, trigger SQL and the Mockito tests (`DeskUsageServiceTest`) were not compiled or run here.

**Known limits**
- Agents are counted from role permissions, so a company-wide role that bundles Desk with other modules counts everyone holding it.
- The monthly ticket count includes tickets already in the system when this patch is applied, grouped by their creation month (only the current month matters).
- The warning strip shows to staff who can see Desk usage (`DESK_MANAGE`); no email warnings yet.
- Uploads through the staff screen check the cap before the transaction, so two uploads at the same instant could both pass at the very edge of the limit.

## 24. Patch 0285 (what changed): the platform-admin inbox (D8)

**A HandyFlow platform capability, not a Desk feature.** It lives in the admin module under `/api/v1/admin/inbox`; the company's own Desk inbox is untouched and never reads any of the new tables. There is no admin screen in this repository, so this patch is the API only.

**The one door into a company's Desk.** The admin module cannot read Desk tables. It calls `DeskPlatformFacade` (public API in the desk package), which only ever returns:
- INTERNAL tickets that are not deleted and **not confidential** (a ticket marked restricted in 0283 never reaches platform staff);
- the public conversation only: a company's internal notes are never returned;
- attachments by name, size and scan state only; file content comes from a separate call (below).
Nothing else of a company's Desk (other channels, knowledge, teams, settings, reports) is reachable, so platform support access does not imply access to unrelated records.

**Who can use it.** The caller must be an active admin whose own database record has the role SUPERADMIN or SUPPORT **and** an unrevoked row in `platform_inbox_grants`. The role is read from the database, not the token. Tenant users' tokens cannot reach the `/admin` routes. Refused attempts are logged. A superadmin manages grants (`GET/PUT/DELETE /grants`); nobody can remove their own access. The migration switches on existing active SUPERADMIN and SUPPORT staff; **file access is not carried over**, it is given on purpose.

**What staff can do** (all on `/api/v1/admin/inbox`):

| Need | How |
|---|---|
| Monitor across companies | `GET /tickets`: filter by company (slug, name or id), status, priority, minimum age in days, text, assigned (`me`, `unassigned`, an admin id), escalated |
| Company context | `GET /tickets/{id}` returns the company's name, slug, contact email, status, usage tier and active modules, plus HandyFlow's own state and notes |
| Assign to HandyFlow staff | `POST /assign`; stored on the platform side (`platform_incident_state`), no longer a note in the company's thread. Only people with inbox access can be assigned |
| Internal conversation | `POST /notes`; stored in `platform_incident_notes`, never visible to the company |
| Talk to the company | `POST /reply` appears in the company's thread as "HandyFlow Support (name)" |
| Escalate / resolve | `POST /escalate` (TIER2 or ENGINEERING, written reason of 10+ characters); `POST /resolve` tells the company in its thread |
| Open a company's file | `POST /attachments/{id}/download` with a written reason; needs the separate file grant; leaves a visible line in the company's thread ("HandyFlow support (name) opened the file x") |
| History | `GET /access-log` for a ticket; every list, view, reply, resolve, assign, escalate, note, file open, refused attempt, grant and revoke is written to `platform_inbox_access_log` (a failed or refused attempt is still recorded, in its own transaction). Changes are also written to `admin_audit_log` |

**Removed.** The older `/api/v1/admin/incidents*` endpoints and their `AdminService` methods are gone: they listed every company's INTERNAL tickets, including confidential ones, and wrote assignment as a comment the company could read. Nothing in this repository called them. `GET /admin-staff` is kept. If an admin screen outside this repository still calls the old endpoints, it must move to the new ones.

**Checked here:** `PlatformInboxRules` was compiled with `javac`; every new file passed a syntax-only compile. The Spring code (`DeskPlatformService`, `PlatformInboxService`, controller, migration V1053) and the Mockito tests (`PlatformInboxRulesTest`, `PlatformInboxServiceTest`, `DeskPlatformServiceTest`) were **not compiled against Spring or run here**.

**Decisions and gaps for you**
1. **Privacy of INTERNAL tickets.** You asked platform staff to monitor INTERNAL tickets, so they can see every company's non-confidential INTERNAL tickets, including ordinary staff-to-staff requests that were never meant for HandyFlow. If you would rather companies choose, the cleaner design is an explicit "send to HandyFlow support" flag on the ticket, with the inbox showing only flagged tickets. The filter lives in one place (`DeskPlatformService.VISIBLE`) so this is a small change.
2. **Admin token roles.** Admin tokens are issued with the role SUPERADMIN for everyone (existing behaviour), so the route guard alone cannot tell SUPPORT from FINANCE. That is why the service checks the database role and grant. The token issue itself is not fixed here.
3. **Assignee filter limits.** "Unassigned" and "escalated" filters pass up to 2,000 ticket ids to the query; beyond that the filter is incomplete.
4. **File grants** start switched off for everyone; a superadmin must grant them.
5. Platform replies do not send email to the requester yet; they appear in the thread, and the company's existing notifications decide whether anyone is told.

## 25. Patch 0286 (what changed): the staff ticket link now works

Notification emails to staff link to `/desk/tickets/<id>`, but the app only had a route for `/desk/<section>`, so the link landed on nothing useful. Added the route `/desk/tickets/:ticketId`: it opens Desk and shows that ticket over the list, loaded through the normal ticket call, so the visibility rules from 0283 apply. A ticket that does not exist, or that the person may not see, shows "That ticket could not be opened" with a link back; closing the ticket returns to `/desk`. The id is checked as a UUID before any request (`ticketIdFromParam`). No backend change: the link the server writes was already correct.

**Checked here:** the new helper has vitest tests (47 Desk tests pass). The page change is covered by the type check only; I have not clicked through it in a browser.

**Known limit:** if the person is signed out, the sign-in page may not return them to the ticket afterwards. That depends on the app's general sign-in redirect, which I have not changed.

## 26. Patch 0287 (what changed): summary counts, customer check, confidential at creation

**Summary counts now respect who is asking.** The numbers above the ticket list (open, in progress, waiting, resolved, urgent, SLA breached, helpdesk, internal, SLA compliance, resolved in 30 days) used to count every ticket in the company, so a confidential ticket still changed a number that someone without access could see. They now come from one query that applies the same rule as the ticket list (`DeskVisibilitySql`, written to say the same thing as `DeskTicketRepository.findVisible`; if one changes, change both). A manager sees company-wide numbers; an agent sees the numbers for the tickets they can see. Meaning of the numbers is unchanged (resolved still counts all resolved and closed tickets, ever).

**A ticket's customer must belong to the company.** `customerId` on a new ticket is checked against the company's customers and refused with `DESK_CUSTOMER_INVALID` otherwise. It only checks the company, not whether the customer was later deleted, so a follow-up to an old ticket for a since-deleted customer still works.

**Raise a ticket as confidential.** The New Ticket form has a "Confidential" box for people with `DESK_MANAGE`: choose HR, payroll, legal or other, and optionally name others who may see it (up to 25). The checks are the same as marking an existing ticket confidential, and happen before anything is saved, so the ticket is never visible as an ordinary one. It is not announced to the company's shared inbox. Tickets from the customer portal can never be confidential; the flag is ignored for them.

**Checked here:** `DeskVisibilitySql` was compiled and run with `javac` (placeholder count matches the arguments). New and changed Spring code (`DeskService`, request record) and the Mockito tests (`DeskServiceSafetyTest` additions, `DeskVisibilitySqlTest`) were not compiled against Spring or run here.

**Known limits**
- The summary query is a second written copy of the visibility rule in SQL; there is no automatic check that it stays in step with the repository query.
- Whoever creates a confidential ticket can change it later (creator rule from 0283); there is still no "confidential" template or default per category.

## 27. Patch 0288 (what changed): type column and filter, category screen

**Ticket list.** A Type column (Incident, Service request, Complaint and so on) and a Type filter sit beside the existing filters. The filter is applied by the server (`GET /tickets?type=COMPLAINT`) together with the visibility rule, so it never widens what a person can see. The choices come from the types the company's profile offers.

**Categories screen (Desk, Setup, Categories; `DESK_ADMIN`).** Until now categories could only be created through the API and never changed. The screen lists every category, including switched-off ones, with how many tickets use each, and lets an admin add, rename, recolour, describe, reorder or switch off a category (`GET /categories/all`, `PUT /categories/{id}`, existing `POST /categories`).
- Names are required (up to 100 characters) and unique ignoring capitals; a duplicate is refused with 409 `DESK_CATEGORY_DUPLICATE` (before, it failed with an unfriendly database error).
- Colour must be `#RRGGBB`; order 0–9999; description up to 500 characters. The screen checks the same rules before saving.
- Switching a category off stops it being offered on new tickets; tickets already filed under it keep it. Categories cannot be deleted, because tickets point to them.
- Changes are written to the audit trail.

**Checked here:** `DeskCategoryRules` was compiled with `javac`; vitest passes (89 tests across Desk and navigation); the type check shows only the two existing `TanksTab.tsx` errors. The Spring changes (`DeskService`, controller, repository query, entity) and the Mockito tests (`DeskServiceSafetyTest` additions, `DeskCategoryRulesTest`) were not compiled against Spring or run here. No migration.

**Known limits**
- The filter does not offer types the company's profile no longer allows but old tickets still carry.
- A new ticket can still be filed under a switched-off category if its id is sent directly; the screen does not offer it.
- The list still loads up to 200 tickets and searches by text in the browser; paging is unchanged.

## 28. Patch 0289 (what changed): email replies and customer ratings

### Replying to a ticket by email

**What exists now.** HandyFlow had no way to receive email at all, so "email replies" could not reopen anything. This patch adds the receiving side: a protected endpoint, `POST /api/v1/desk/portal/inbound-email`, that a mail provider (or a small relay) calls once for each incoming message. A reply goes through exactly the same path as a reply typed in the customer portal, so the rules from 0282 apply unchanged: it joins the thread, resumes a ticket waiting on the customer, reopens a recently resolved ticket, or starts a linked follow-up for a closed one, and staff are notified as usual.

**How a reply finds its ticket.** Emails to customers now carry a reply address of the form `desk+<ticket token>@<your mail domain>`. The token is the same secret the customer's portal link already uses, so only someone who received the email can answer into the ticket. Tickets are never matched by subject line or sender address, because those can be forged.

**Safeguards.** Switched off until set up (the endpoint answers 404). The provider must send a shared secret in `X-Desk-Inbound-Secret`. A message id seen before is ignored, so a provider that delivers twice cannot add two comments (table `desk_inbound_messages`, V1054). Automatic messages (out-of-office, delivery failures, bulk mail) are recorded and ignored. Quoted earlier messages and signatures are removed, leaving only the new text. An empty reply (only quotes) is ignored.

**Setting it up (you or whoever runs your mail):**
1. Choose a mail domain that your provider can receive for, for example `support.handyflow.co.za`.
2. Configure the provider (Mailgun, SendGrid, Postmark, or a small forwarder) to POST every message sent to `desk+*@thatdomain` as JSON to `/api/v1/desk/portal/inbound-email` with the header `X-Desk-Inbound-Secret`. The body fields are `from`, `fromName`, `to`, `subject`, `text`, `messageId`, and optionally `autoSubmitted` and `precedence` (the `Auto-Submitted` and `Precedence` headers). Providers use their own field names, so a few lines of mapping are likely needed; I have not built an adapter for any particular provider.
3. Set `handyflow.desk.inbound-email.secret` and `handyflow.desk.inbound-email.domain` (and `.prefix` if not `desk`). With both set, emails to customers carry the reply address and a line saying they can reply to the email.

**Not checked:** the sender's address is not compared with the ticket's requester, so a customer who forwards the email to a colleague, who then replies, is accepted (the reply shows the colleague's name). Attachments on incoming emails are ignored. The tickets' text-only body is used; HTML-only emails come through empty unless the provider also supplies text.

### Customer satisfaction (CSAT)

- **Asking.** The "ticket resolved" email now shows links 1 to 5. A link opens the portal ticket page with that score ready to confirm; it does not save anything by itself, so email scanners that open links cannot rate for the customer.
- **Rating.** Once a ticket is resolved or closed, its portal page shows "How did we do?" with 1 to 5 and an optional comment (up to 1,000 characters). One rating per ticket; the customer can change it. Before the ticket is resolved the request is refused (409 `DESK_CSAT_NOT_YET`).
- **Reading.** Staff see "Customer rating" in a ticket's details, and people with `DESK_MANAGE` get a "Customer rating (30 days)" card with the average and the number of ratings (`GET /csat` also returns the share rating 4 or 5, and the spread). Like the other counts it only covers tickets the person can see.
- Table `desk_csat` (V1054).

**Checked here:** `DeskInboundEmail` and `DeskCsatRules` were compiled and exercised with `javac` (all checks passed, including the quote-stripping and address parsing); vitest passes (54 Desk tests). The services, controller, email changes and the Mockito tests (`DeskCsatAndInboundTest`, `DeskInboundEmailTest`, `DeskCsatRulesTest`) were not compiled against Spring or run here, and nothing was tested against a real mail provider.

**Known limits**
- Processed message ids are kept forever; there is no clean-up job yet.
- Rating requests are only emailed when the ticket has a requester email; tickets resolved after a long pause are still ratable from the link.
- A reopened ticket keeps its old rating until the customer rates again.

## 29. Patch 0290 (what changed): problem, change and major-incident records

### What these are

- **Problem** (`PRB-2026-000001`): the underlying cause behind several tickets. Goes New, Investigating, Known error (needs a workaround) or Resolved (needs the root cause and the resolution), then Closed.
- **Change** (`CHG-...`): planned work that could affect service. Goes Draft, Submitted, Approved or Rejected, Scheduled, Implementing, Completed, Failed or Cancelled.
- **Major incident** (`MI-...`): a serious outage being handled now. Declared on creation (severity SEV1 to SEV3), Investigating, Mitigated, Resolved (needs the resolution), then Closed (needs a review; a declared incident closed without ever being resolved needs a reason, for a false alarm).

A new "Problems & changes" section appears in Desk (anyone with `DESK_READ` can read; `DESK_MANAGE` is needed to create, edit, move, link and add notes). Each record has a timeline of notes and status moves, and each linked ticket shows the records it belongs to ("Linked records" in the ticket's details).

### Rules worth knowing

- **Plan tiers.** Creating a change needs the Enterprise tier (change management); declaring a major incident needs Business or Enterprise. Problems are in every tier. Existing records can always be read and finished if a company later drops a tier.
- **Change approval.** A *standard* change (must be low risk) is approved the moment it is sent. A *normal* or *emergency* change needs a named approver, and only that person can approve or reject it; whoever raised the change cannot be its approver. Rejecting needs a reason. A rejected change goes back to draft-style editing.
- **Plan is locked** once a change is sent for approval (it can be edited again if rejected). A change cannot be sent without an implementation plan, a back-out plan, a planned window (end after start); a high-risk change also needs a test plan.
- **Clashing windows.** A change shows "Overlaps with CHG-..." when its window overlaps another approved, scheduled or implementing change. It is a warning, not a block.
- **Linking tickets.** Up to 200 per record, by ticket number. You can only link a ticket you can see, and **confidential tickets cannot be linked at all**. If you can see a record but not all of its tickets, you see how many you cannot see ("3 tickets (1 you cannot see)"), not what they are.
- **Concurrent edits.** Two people moving the same record at once: the second is told "Someone else changed this record" instead of overwriting.
- Everything is written to the audit trail (`DESK_RECORD_CREATED`, `_UPDATED`, `_STATUS_CHANGED`, `_APPROVAL`).

### Tables (V1055)

`desk_records`, `desk_record_counters` (numbering per company, type and year), `desk_record_tickets`, `desk_record_updates`.

### API

`/api/v1/desk/records` (list with `kind`, `status`, `q`; get; create; update; `/transition`; `/decision`; `/notes`; `/tickets` link and unlink) and `GET /api/v1/desk/tickets/{id}/records`.

### Checked here

`DeskRecordRules` was compiled and run with `javac` (36 checks, all passed, matching `DeskRecordRulesTest`). Frontend: `tsc` is clean and vitest passes (60 Desk tests). **The Spring Java (service, controller, DTOs, migration SQL) and the Mockito tests (`DeskRecordServiceTest`, `DeskRecordRulesTest`) were not compiled against Spring or run here, and the SQL was not run against PostgreSQL.** Please run `mvn test` from `platform` and apply the migration on a copy first.

### Known limits

- The approver is only checked to be an active user. If they lack `DESK_MANAGE` they cannot press Approve, and the change sits in Submitted until someone moves it to Cancelled or the approver is given the permission. Pick approvers who can manage Desk.
- Nobody is emailed or notified about major incidents, approval requests or decisions yet.
- Resolving a problem does not resolve its linked tickets; do that from the tickets.
- No search across records beyond title and number, no calendar view of changes, and no reopening a finished record.
- Record numbers are not reused if a creation fails after the number was taken inside a rolled-back transaction (the counter rolls back with it), but there is no cap on records per company.

## 30. Patch 0291 (what changed): reports and analytics

A new **Reports** section in Desk (needs `DESK_MANAGE`). Pick a period (last 7, 30 or 90 days, or your own dates; up to 366 days, not in the future) and it shows:

- **Every plan:** tickets created, tickets resolved, open now, share of resolved tickets that met their SLA, first responses that were late, a per-day chart of created and resolved (with a "show as a table" view), breakdowns by priority, type and status for tickets created in the period, and open tickets by age (0-1, 2-7, 8-30, over 30 days).
- **Enterprise plan only** (`DESK_ENTERPRISE_REPORTING`): average first response, average and median time to resolve, average customer rating, tickets and resolve time per category (top 20), agent workload (open now, resolved in the period, average resolve time), and **Download tickets (CSV)**. On other plans the page shows a note instead of these, and the CSV is refused with 403.

**Who sees what.** Every figure uses the same visibility rule as the ticket list, so a person only gets numbers for tickets they may see; a confidential ticket never counts toward someone without access. Two people can therefore see different totals. Days are South African days.

**CSV.** Tickets created in the period: number, type, subject, status, priority, category, assigned to, created, resolved, SLA breached. At most 5,000 rows (409 `DESK_REPORT_TOO_LARGE` otherwise). Cells starting with `=`, `+`, `-` or `@` get a leading apostrophe so a spreadsheet does not run them as formulas; this also means a subject starting with a minus sign shows with the apostrophe.

**API.** `GET /api/v1/desk/reports?from=&to=` and `GET /api/v1/desk/reports/tickets.csv?from=&to=`. No new tables.

**Checked here:** `DeskReportRules` compiled and run with `javac` (all checks passed, matching `DeskReportRulesTest`); `tsc` clean; vitest passes (64 Desk tests). **The Spring Java (`DeskReportService`, controller) and the Mockito test were not compiled against Spring or run here, and none of the SQL was run against PostgreSQL.** The queries (filtered counts, percentile, grouping) are the part most worth checking on real data.

**Known limits**
- Day buckets assume timestamps are stored in UTC (as the rest of Desk does).
- "Resolved within SLA" counts tickets resolved in the period whose SLA was not breached; a ticket that was reopened and resolved again counts at its latest resolution.
- Agent workload groups by name, so two people with the same name would be merged.
- No scheduled or emailed reports, no saved report views, and no breakdown by team or customer yet.

## 31. Patch 0292 (what changed): workflow automation

A new **Automation** section in Desk (Setup group, `DESK_ADMIN`). A rule says: *when* something happens to a ticket, *if* the conditions match, *do* these actions.

- **When:** a ticket is created, a customer replies, or a ticket changes status.
- **Conditions** (all that are set must match; blank means any): channel, priority, category, text in the subject or description, and (for status changes) the new status. A "type" condition exists in the API but has no field on the screen yet.
- **Actions** (up to 5, run in order): assign to a person, put in a team, set the category, set the priority (this recalculates the SLA exactly like changing it by hand), add an internal note (shown as written by "Automation: <rule name>"). Each kind of action can appear once, except notes.
- **Safety.** Rules run only after the ticket change has been saved, each in its own transaction, so a broken rule can never stop a ticket being created, replied to or changed, and never stops the other rules. Rules never touch **confidential** or **closed** tickets. What a rule does never starts another rule, so there can be no loops. At most 50 rules per company.
- **Plan.** Creating a rule or switching one on needs advanced automation (Business and Enterprise). If a company later drops to a lower plan, its saved rules stop running (switching them off or deleting them is always allowed).
- **Log.** "What ran recently" lists each run: Done, Partly done or Failed, with what went wrong. Managers can read it (`DESK_MANAGE`), limited to tickets they may see. The "Automation runs this month" meter on the plan page now counts these runs (previously "not counted yet"). The meter uses the calendar month in UTC, so runs in the first or last hours of a South African month can land in the neighbouring month.
- **Tables (V1056):** `desk_automation_rules`, `desk_automation_runs`. API: `/api/v1/desk/automation/rules` (list, create, update, delete) and `/api/v1/desk/automation/runs`.

**Checked here:** `DeskAutomationRules` compiled and run with `javac` (all checks passed, matching `DeskAutomationRulesTest`); `tsc` clean; vitest passes (68 Desk tests). **The Spring Java (service, listener, controller, the hooks added to `DeskService`, the usage-meter change) and the Mockito tests (`DeskAutomationServiceTest`; `DeskUsageServiceTest` was edited to expect the meter to be counted) were not compiled against Spring or run here, and the migration was not run.** In particular, please confirm on a real database that a rule fires after a ticket is created through the portal and through the staff screen.

**Known limits**
- Rules run in the same thread right after the commit, so a slow rule delays that request's response slightly; there is no queue or retry. A failed run is logged and not retried.
- Rules act as the person whose request triggered them (their visibility applies), so an action can fail with "not found" if that person cannot see the ticket; the log shows it as Failed.
- Customer-reply rules do not fire when a reply starts a linked follow-up ticket; the new follow-up fires "ticket created" instead.
- A reply that reopens a ticket fires "customer replied" but not "status changed".
- No scheduled or time-based rules (for example "no reply for 3 days"), no emails or notifications as actions, and no per-rule run limit.

## 32. Frontend polish (patch 0294)

The screens added in this round (Problems & changes, Reports, Automation, Categories) were rebuilt on a small shared kit in `handyflow-web/src/pages/desk/`: `desk.css` (buttons, fields, cards, tabs, tables, dialogs, loading skeletons) and `deskUi.tsx` (buttons, labelled fields, cards, empty states, a confirm dialog, status chips). They use the app's theme tokens, so light and dark follow the rest of the product.

- **Feedback.** Saves, moves and deletes show a toast; failures show the server's message. Destructive moves (deleting a rule, finishing a record for good) ask first in a dialog that Escape cancels. Lists show loading skeletons and friendly empty states instead of blank space.
- **Reports.** Summary tiles, a daily chart with gridlines, axis numbers and a tooltip that follows the pointer and the arrow keys, plus a "Show as a table" fallback. The Enterprise-only part shows a plain "not part of your plan" panel.
- **Fixes found while looking at the screens.** The ticket KPI strip and the New Ticket / Export buttons appeared on every Desk section; they now show on Tickets only. Record numbers no longer break across lines on a phone. The automation run log turns into small cards on a phone. Status lines on a record's timeline read "New to investigating" instead of raw codes.

**Actually looked at (screenshots of the real app against fake data, light 1280px, dark 1280px, phone 390px):** Tickets, Problems & changes list, one problem's detail, Reports, Automation, Categories. **Not looked at:** the create/edit forms and dialogs open, the Changes and Major incidents tabs, the customer portal rating card, the ticket detail screen's linked-records and rating rows, and the empty states in dark/phone. The fake data does not prove the real server's replies match; `tsc` and 70 Desk vitest tests pass. No Java was touched.
