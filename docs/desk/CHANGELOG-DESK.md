# Desk changelog

Which patch added which part of Desk, in the order applied. Patch numbers are this project's own sequence; migration numbers are Flyway versions. Detail for each patch is in `DESK-AUDIT-2026-12-02.md` (the section number is given). The "Checked" column says what the author could verify at the time: **rules** = pure rule classes compiled and run with `javac`; **FE** = frontend type check and Desk unit tests; **Spring not run** = service, controller and SQL were written but not compiled or run by the author.

| Patch | Migration | What it added | Audit section | Checked |
|---|---|---|---|---|
| (original) | V36, V145 | Ticket tool: categories, tickets, comments, SLA policies, anonymous portal API, wall-clock SLA with pause, hourly breach sweep | 1 to 7 | |
| 0273 | none | Safety fixes: status transition guard, anonymous input forced to safe values, tenant-checked assignee and category, HTML escaping in emails, configurable links, atomic numbering, honest "company not found", rate limits and size limits on public endpoints, closed-ticket rules, audit entries, input validation | 9 | rules; Spring not run |
| 0274 | V1044 | Operating profiles (business helpdesk, IT/ESM), ticket types, impact and urgency, priority grid, settings and classify endpoints | 12 | rules; Spring not run |
| 0275 | none | Customer portal web pages: submit and track | 13 | FE; not opened in a browser |
| 0276 | none | Staff screens: New Ticket form (type, impact, urgency, override reason), ticket details, and the Settings page (profile, priority grid, portal address) | 14 | FE |
| 0277 | V1045 | Business-hours SLA: calendar and holidays, first-response and resolution clocks, policy snapshot, pause by working time, priority change recomputes deadlines, first-response sweep | 15 | rules (21 cases); Spring not run |
| 0278 | V1046 | Opt-in SLA warning rules, SLA history, "SLA met (30 days)" | 16 | rules; Spring not run |
| 0279 | V1047 | Service catalogue, request forms, single-approver approvals, customer catalogue page, Approvals screen | 17 | rules (20 cases); Spring not run |
| 0280 | V1048 | Ticket attachments with a safety gate (size, type, name, malware scan), sharing, customer uploads | 18 | rules (25 cases); Spring not run |
| 0281 | V1049 | Knowledge base: articles, publish/archive, search, suggestions on tickets and the request form, feedback | 19 | rules (26 cases); Spring not run |
| 0282 | V1050 | Numbering `PREFIX-YYYY-NNNNNN` from atomic counters; customer reply reopens or starts a follow-up; reopen window and SLA policy settings | 20, 21 | rules (14+16+7); Spring not run |
| 0283 | V1051 | Visibility rules: `DESK_VIEW_ALL`, `DESK_CONFIDENTIAL`, teams, confidential tickets, access log. Fixes a compile error left by 0282 | 22 | rules (28 cases); Spring not run |
| 0284 | V1052 | Plan tiers and meters (agents, tickets, storage, articles, automation runs), warnings, optional hard caps (off), tier features, provisional limits | 23 | rules (12 cases); Spring not run |
| 0285 | V1053 (admin) | Platform-admin support inbox: narrow facade, grants, access log, escalation, file access with reason. Removed the old admin incident endpoints | 24 | rules; Spring not run |
| 0286 | none | `/desk/tickets/:ticketId` link from staff emails now opens the ticket | 25 | FE (47 tests) |
| 0287 | none | Summary counts respect visibility; `customerId` checked against the company; raise a ticket as confidential at creation | 26 | rules; Spring not run |
| 0288 | none | Ticket Type column and filter; Categories screen (add, rename, recolour, reorder, switch off) | 27 | rules; FE (89 tests across Desk and navigation) |
| 0289 | V1054 | Email replies into tickets (protected endpoint, secret, de-duplication, quote stripping); customer ratings (CSAT) | 28 | rules; FE; Spring not run; no real provider tested |
| 0290 | V1055 | Problems, changes and major incidents with workflows, approvals, ticket links, timeline; plan gating | 29 | rules (36 cases); FE (60); Spring not run |
| 0291 | none | Reports and analytics, Enterprise extras and CSV | 30 | rules; FE (64); Spring not run |
| 0292 | V1056 | Workflow automation: rules, safe execution after commit, run log, automation meter | 31 | rules; FE (68); Spring not run |
| 0293 | none | Documentation only | | |
| 0294 | none | Frontend polish of the Problems & changes, Reports, Automation and Categories screens: shared UI kit, toasts, confirm dialogs, skeletons, chart with table view; Tickets-only KPI strip and buttons; phone fixes; text fixes | 32 | FE (70 tests); screenshots of six screens in light, dark and phone |
| (this set) | none | This documentation set: README, user, admin, customer, business-rules, security, architecture, data-model, API, operations, testing, limits, glossary, changelog | | Read from source; not run |

## Behaviour changes worth remembering (they surprised people)

| From | Change | Who is affected |
|---|---|---|
| 0273 | Invalid status actions now fail with 409 instead of silently working; closed tickets cannot be edited, assigned or replied to; anonymous tickets are always NORMAL priority | Anyone who relied on the old looseness |
| 0282 | New tickets use the `HD-2026-000123` format; old numbers untouched; a customer reply may reopen or start a follow-up instead of just adding a comment | Everyone |
| 0283 | **`DESK_READ` alone no longer shows every ticket.** Managers and administrators got `DESK_VIEW_ALL` automatically | Roles with only `DESK_READ` |
| 0284 | Counts of tickets, agents and storage are now metered; warnings appear at 80% and 90% | Companies with a tier assigned |
| 0285 | Old admin incident endpoints removed | Any admin screen outside this repository still using them |
| 0287 | Dashboard numbers now show only what the viewer can see | Managers comparing totals with agents |
| 0292 | If a company drops below the advanced-automation plan, saved rules stop running | Business and Enterprise downgrades |

## Migration index

V36 foundation · V145 SLA pause · V1044 settings and matrix · V1045 calendar · V1046 warnings and SLA events · V1047 catalogue and approval · V1048 attachments · V1049 knowledge base · V1050 numbering and reopening · V1051 teams and confidential · V1052 usage and tier features · V1053 platform inbox (admin) · V1054 inbound email and CSAT · V1055 records · V1056 automation. Next free: V1057 (verify in the folder).
