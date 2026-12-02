# Desk: known limits, open decisions and roadmap

A single list of what Desk does not do yet, what still needs an owner's decision, and a suggested order of work. Compiled on 2026-12-02 from the audit notes and from reading the screens and code while writing this documentation set. Items marked **found while documenting** were not in the earlier audit.

Severity words: **Blocker** (stops a normal company working), **High** (a visible hole), **Medium**, **Low**.

## 1. Gaps in the staff screens

| # | Gap | Severity | Notes |
|---|---|---|---|
| S1 | **No way to assign a ticket from the screens** (**found while documenting**) | Blocker for teams that assign by person | The server supports it (`POST /tickets/{id}/assign/{userId}`) and emails the assignee, and a ticket's team can be set on the Access tab, but neither the New Ticket form nor the ticket header has an assignee control. Assignment today happens through automation rules or the API |
| S2 | **No way to edit a ticket after creating it** (**found while documenting**) | High | Subject, description, category, priority, type, impact and urgency cannot be changed from the screen. The server has `PUT /tickets/{id}` and `POST /tickets/{id}/classify` (a priority change also moves the SLA deadlines) but no button calls them |
| S3 | **SLA hours per priority have no screen** (**found while documenting**) | High | Only `GET/PUT /sla` (API). Defaults were seeded for one pilot company only; elsewhere resolution falls back to 72 hours and there is no first-response deadline until all four priorities are set |
| S4 | The ticket list loads at most 200 tickets and searches by text in the browser | High at volume | Older tickets are unreachable by search; "Export" exports what is on screen. Needs server-side search and paging (the same fix the Creative job list needs) |
| S5 | The screen offers **Close** only from Resolved | Low | The server also allows closing from open statuses |
| S6 | No bulk actions, saved views, queue views, templates or macros | Medium | |
| S7 | No mobile screens | Medium | The API works on mobile; the web pages are responsive, but there is no dedicated mobile ticket list and detail |
| S8 | Create and edit forms, dialogs, the Changes and Major incidents tabs, the portal rating card and empty states in dark and phone were not visually checked | Medium | See TESTING-GUIDE section 4 |
| S9 | A staff link to a deleted or invisible ticket shows "That ticket could not be opened"; a signed-out person may not return to the ticket after signing in | Low | Depends on the app's general sign-in redirect |

## 2. Gaps in rules and features

| # | Gap | Severity |
|---|---|---|
| R1 | One approver per catalogue item and per change; no multi-step, "any of these", delegation, reminders or timeouts | Medium |
| R2 | Approvers are only checked to be active users; one without `DESK_MANAGE` cannot approve and the item stalls | Medium |
| R3 | No per-customer, per-category or per-item SLA policies; no priority-based first-response vs resolution mix beyond the two clocks | Medium |
| R4 | The calendar's time zone or hours changing does not rebase tickets already paused; a ticket created while working hours were off keeps wall-clock deadlines | Low |
| R5 | Closing a ticket while it is paused leaves `paused_at` set | Low |
| R6 | SLA percentages for working-hours tickets are estimates on the clock face; the sweep is hourly, so flags and warnings can be an hour late | Low |
| R7 | Warnings are email-only; there are no in-app notifications and no emails for major incidents, change approvals or decisions | Medium |
| R8 | Automation: no time-based rules ("no reply for 3 days"), no email or notification actions, no queue or retry, runs in the request thread; actions fail if the triggering person cannot see the ticket; a customer reply that starts a follow-up fires "created" not "replied"; a reopening fires "replied" not "status changed" | Medium |
| R9 | Reports: no scheduled or emailed reports, no saved views, no breakdown by team or customer, agent workload merges equal names, day buckets assume UTC storage | Medium |
| R10 | Knowledge base: plain text only (no formatting or images), no categories screen, no versions or review dates, feedback not de-duplicated, suggestions by words not meaning | Medium |
| R11 | Attachments: no text or CSV, scanned once on arrival, delete is permanent, files belong to the ticket not to a comment, storage is the platform default (decision D6 open) | Medium |
| R12 | Problem and change records: no calendar view of changes, no reopening a finished record, search is title and number only, resolving a problem does not touch its tickets | Low |
| R13 | Confidential: cannot be a default per category; an ordinary ticket marked confidential later has already existed as ordinary; whoever creates one can change it later | Medium |
| R14 | Visibility: `DESK_VIEW_ALL` is company-wide; no department or "Desk environment" scoping for managers | Medium |
| R15 | Email-in: sender not matched to requester; HTML-only mail arrives empty; attachments dropped; no provider adapter; processed ids kept forever | Medium |
| R16 | Customer reply deduplication compares exact text for two minutes | Low |
| R17 | `customerId` is checked against the company when a ticket is created but not for later deletion of that customer | Low |
| R18 | No audit event for edits to subject, description or category, or for ordinary comments | Low |
| R19 | Ticket types: no per-type workflows, mandatory resolution fields or resolution codes; no parent/child tickets, watchers, merge or CC | Medium |
| R20 | No queues with skills-based routing; assignment is by person or team only | Medium |

## 3. Operational and security hazards

| # | Item | Severity |
|---|---|---|
| O1 | **A reverse proxy would break the public pages' rate limits for everyone** (counters key on the connection address). Change `RateLimitFilter` first | Blocker if a proxy is added |
| O2 | Portal tokens never expire or rotate; anyone with a link can act as the customer | Medium |
| O3 | No retention, archive, export or erasure routines; no clean-up of inbound message ids, automation runs, SLA events or logs | High for data-protection |
| O4 | Admin tokens carry SUPERADMIN for everyone; the inbox compensates by checking the database role and grant | Medium |
| O5 | Platform staff see all companies' non-confidential INTERNAL tickets (privacy decision below) | Medium |
| O6 | Visibility rule exists twice (repository and `DeskVisibilitySql`) with no automatic equivalence check | Medium |
| O7 | The Spring services, the SQL and the Mockito tests have not been run by the author; first full build may expose errors | High until a green `mvn test` |
| O8 | Leftover `DeskFacade` class (the billing scheduler no longer calls it) | Low |
| O9 | The seeded SLA rows and the original module/permission rows were created for one pilot company | Medium: confirm every other company has what it needs |

## 4. Decisions still needing an answer

| ID | Decision | State | Suggested answer |
|---|---|---|---|
| D2 | Which ticket types first | Assumed (incident, service request, enquiry, complaint, plus the profile extras) | Confirm |
| D3 | SLA scope | Built as recommended (business calendar, two clocks, snapshot) | Confirm; decide per-customer/category policies |
| D6 | Where attachments are stored | **Open.** Current behaviour: platform document storage plus scanner | Decide; moving to an object store is a platform change |
| D7 | Real plan limits and prices | **Open.** Limits in the database are provisional placeholders | Supply limits per tier before switching hard caps on |
| (ticket counting) | Does a ticket count once at creation, with spam/test/merged/deleted not excluded | Built that way; needs confirmation | Add a spam/test marker if those should not count |
| (INTERNAL privacy) | May platform staff see ordinary INTERNAL tickets, or only those flagged "send to HandyFlow support" | Built as "all non-confidential INTERNAL" | The flag design is safer and a small change |
| (admin token roles) | Fix admin token role issuing | Not fixed | Fix in the admin module |
| (email provider) | Which mail provider for email-in; an adapter | None chosen | Choose one; build a small mapper |
| (retention) | Retention period per ticket type; erasure and export procedure; whether confidential HR/payroll content may live in Desk | Not decided | Decide with whoever owns data protection |
| (assign and edit) | Priority of the missing assign/edit/SLA screens | New | Treat S1 to S3 as the next patch |

Decisions already taken and built: D1 customer portal pages (0275); D4 ticket numbers (0282); D5 visibility and confidential (0283); D8 platform admin inbox (0285); D9 reopening (0282).

## 5. Suggested roadmap (a proposal, not a commitment)

| Order | Work | Why now | Size |
|---|---|---|---|
| 1 | **Desk screens catch-up:** assign control (header and New Ticket), edit and classify on Details, SLA policy editor in Settings, Close from any open status | S1 to S3 are things an agent or admin needs on day one | Small to medium, frontend plus tiny backend |
| 2 | **Ticket list at volume:** server-side search and paging, default to open and recent, saved filters, "my tickets" and team views | S4 | Medium (needs a backend change) |
| 3 | **First green build:** run `mvn test`, fix wiring errors, run migrations on a copy, run the manual checklist in TESTING-GUIDE | O7 | Small to medium |
| 4 | **Rate limit behind a proxy** and decide hosting | O1 | Small, but must precede any proxy |
| 5 | **Data protection:** retention settings, clean-up jobs, export and erasure for one requester, portal-token expiry/rotation | O2, O3 | Medium |
| 6 | **Notifications:** in-app and email for approvals, change decisions, major incidents, SLA warnings | R7 | Medium |
| 7 | **Approvals v2:** multi-step, any-of, delegation, reminders | R1, R2 | Medium |
| 8 | **Automation v2:** time-based rules, notification actions, queue and retry | R8 | Medium to large |
| 9 | **Email-in hardening:** provider adapter, sender match option, HTML fallback, clean-up job | R15 | Small to medium |
| 10 | **Queues and skills routing; per-customer SLA policies; ticket relations (parent/child, merge, watchers)** | R3, R19, R20 | Large |
| 11 | **Mobile ticket list and detail** | S7 | Medium |
| 12 | **Analytics v2:** scheduled reports, saved views, team and customer breakdowns | R9 | Medium |
| 13 | **Plan and prices:** confirm limits, switch caps on for pilot companies, add billing integration | D7 | Depends on commercial decisions |

The original plan also lists AI assistance (recommendations, summaries) as a later phase after an explicit decision; nothing of the kind is built, and the audit advises against agent "burnout scoring" without a policy decision.
