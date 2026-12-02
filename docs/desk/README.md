# HandyFlow Desk: documentation set

Desk is HandyFlow's service desk and helpdesk module. A company uses it to receive requests from customers and staff, track each one to resolution against a service-level deadline, and learn from the pattern of requests over time.

This set was written on 2026-12-02 from the source code and the build notes in `DESK-AUDIT-2026-12-02.md`. It describes what the code is built to do. **It has not been checked against a running system:** the author could compile and run only the pure-rule classes, not the Spring services or the SQL (see `TESTING-GUIDE.md`, section 5, for exactly what that means). Where a statement rests on that gap, the page says so.

## Who should read what

| You are | Start with | Then |
|---|---|---|
| A support agent or team lead | [USER-GUIDE-AGENTS.md](USER-GUIDE-AGENTS.md) | [GLOSSARY-AND-FAQ.md](GLOSSARY-AND-FAQ.md) |
| A company's Desk administrator | [ADMIN-GUIDE.md](ADMIN-GUIDE.md) | [BUSINESS-RULES.md](BUSINESS-RULES.md), [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) |
| Someone writing instructions for customers | [CUSTOMER-PORTAL-GUIDE.md](CUSTOMER-PORTAL-GUIDE.md) | |
| A developer joining the module | [ARCHITECTURE.md](ARCHITECTURE.md) | [DATA-MODEL.md](DATA-MODEL.md), [API-REFERENCE.md](API-REFERENCE.md), [TESTING-GUIDE.md](TESTING-GUIDE.md) |
| Whoever deploys and runs HandyFlow | [OPERATIONS-RUNBOOK.md](OPERATIONS-RUNBOOK.md) | [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) |
| A product owner deciding what is next | [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md) | [CHANGELOG-DESK.md](CHANGELOG-DESK.md) |
| Building the HandyFlow admin screen | [PLATFORM-INBOX-API-CONTRACT.md](PLATFORM-INBOX-API-CONTRACT.md) | |

## The documents

| File | What it answers |
|---|---|
| [USER-GUIDE-AGENTS.md](USER-GUIDE-AGENTS.md) | How do I work tickets, approvals, the knowledge base, problems and changes, and reports? |
| [CUSTOMER-PORTAL-GUIDE.md](CUSTOMER-PORTAL-GUIDE.md) | What can a customer do without signing in, and what do they see? |
| [ADMIN-GUIDE.md](ADMIN-GUIDE.md) | How do I set Desk up for my company, and what should I check before going live? |
| [BUSINESS-RULES.md](BUSINESS-RULES.md) | Exactly how do statuses, priority, SLA clocks, reopening, approvals, usage counting and automation behave? |
| [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) | Who can see what, how the public pages are protected, what is audited. |
| [ARCHITECTURE.md](ARCHITECTURE.md) | How is the module built, and what are its boundaries with other modules? |
| [DATA-MODEL.md](DATA-MODEL.md) | Which tables exist, what is in them, and which migration added them. |
| [API-REFERENCE.md](API-REFERENCE.md) | Every endpoint, who may call it, its limits and its error codes. |
| [OPERATIONS-RUNBOOK.md](OPERATIONS-RUNBOOK.md) | Settings, scheduled work, email-in setup, monitoring, troubleshooting, upgrades. |
| [TESTING-GUIDE.md](TESTING-GUIDE.md) | What tests exist, how to run them, and a manual acceptance checklist. |
| [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md) | What does not work yet, which decisions are still open, what comes next. |
| [GLOSSARY-AND-FAQ.md](GLOSSARY-AND-FAQ.md) | Terms and common questions. |
| [CHANGELOG-DESK.md](CHANGELOG-DESK.md) | Which patch added which feature, and which migration. |
| [DESK-AUDIT-2026-12-02.md](DESK-AUDIT-2026-12-02.md) | The original audit and the patch-by-patch build notes (the history behind this set). |
| [PLATFORM-INBOX-API-CONTRACT.md](PLATFORM-INBOX-API-CONTRACT.md) | The platform-admin support inbox API, for the admin app. |

## Desk in one page

**Two kinds of requester.**
- *Customers* and anyone outside the company use public pages with no sign-in: a request form, a service catalogue, a knowledge base, and a private tracking link per ticket (also reachable by replying to the notification email, once email-in is set up).
- *Staff* work in the Desk screens inside HandyFlow, with permissions deciding what each person sees.

**What a ticket is.** One request with a reference such as `HD-2026-000123`, a type (incident, service request, enquiry, and others), a priority, a status, an optional assignee and team, a conversation (public replies and internal notes), files, and two SLA deadlines (first response and resolution).

**What surrounds tickets.**

| Area | In short |
|---|---|
| Priority | Impact and urgency set priority through a 3x3 grid each company can change |
| SLA | Hours per priority; optional working-hours-only clocks with holidays; optional warning emails; history of warnings and misses |
| Service catalogue | Request forms with up to 20 questions; optional single approver |
| Knowledge base | Draft, publish, archive; customer or staff audience; plain-word search and suggestions |
| Visibility | Teams, confidential tickets, and an access log; a plain `DESK_READ` no longer shows every ticket |
| Reopening | A customer reply can reopen a resolved ticket within a window, or start a linked follow-up |
| Problems, changes, major incidents | Separate records linked to tickets, each with its own workflow |
| Automation | If-this-then-that rules on create, customer reply, status change |
| Reports | Volumes, SLA, ageing, breakdowns; extra analysis and CSV on the Enterprise plan |
| Plans and usage | Four tiers, five meters, optional hard caps (off by default) |
| Platform support | HandyFlow's own staff can monitor INTERNAL tickets through a separate, audited inbox |

## Status of the module on 2026-12-02

- Built through patch 0294 (frontend polish). Migrations V1044 to V1056 (V1053 belongs to the admin module).
- Everything above exists in code. What is **not** done is listed in [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md): among the larger items, there are no mobile screens, no multi-step approvals, no time-based automation rules, no per-customer or per-category SLA policies, and several decisions (D6 attachment storage, real plan limits and prices) still need an owner's answer.
- The author's checks: pure rule classes compiled and run; frontend type-check and 70 Desk unit tests pass; the screens added in 0294 were looked at in light, dark and phone widths against made-up data. The Java services, SQL and Mockito tests were written but not run by the author.

## Conventions used in these documents

- Permissions are written in capitals (`DESK_MANAGE`). They are assigned to roles in HandyFlow's user management.
- "Company" is the HandyFlow tenant that owns the Desk. "Customer" is the person asking for help, who may or may not be in the company's customer list.
- Times shown to people are South African time (Africa/Johannesburg) unless a company's Desk calendar sets another time zone for SLA arithmetic.
- Paths beginning `/api/v1/` are server endpoints; paths beginning `/desk` or `/support` are pages in the web app.
