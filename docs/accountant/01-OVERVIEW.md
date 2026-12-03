# Accountant module: overview

## 1. What it is

The Accountant module is HandyFlow's practice management system for accounting and tax practices in South Africa. It lets a practice run its **clients, compliance deadlines, work, billing, books, workpapers and FICA obligations** in one place, with controls that separate the person who prepares from the person who approves.

It is a module of the shared HandyFlow platform: it uses the platform's tenants (one tenant is one practice), users, roles, permissions, email, document store and general ledger.

**What it is not:** it is not an accounting package for the practice's *clients* (it does not replace Pastel, Xero or Sage as the clients' books, though it holds a simple journal and chart of accounts per client), and it is **not connected to SARS, CIPC or any screening service**. It records, reminds and controls; it does not file.

## 2. Who uses it

| Person | What they do in the module |
|---|---|
| **Partner / practice owner** | Signs off financial years, closes and reopens client months, approves tax and risk rules, confirms VAT registration, issues tax invoices, sees practice-wide figures |
| **Manager / senior accountant** | Runs a portfolio of clients, reviews workpapers and years, posts journals, raises fee notes |
| **Junior / preparer** | Logs time, prepares journals and workpapers, uploads documents; cannot approve their own work |
| **Billing clerk** | Raises fee notes, records payments, logs time |
| **FICA / compliance officer** | Verifies FICA documents, keeps risk profiles and PEP checks, owns the risk rules |
| **Read-only reviewer** | Sees everything, changes nothing |
| **Practice administrator** | Sets up users and roles; does **not** automatically hold the sensitive approval permissions |
| **The practice's client** | Uses the client portal to see fee notes, upload FICA documents, answer document requests and see deadlines |

Seven starting role definitions are in [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md).

## 3. What it does

| Area | Capability |
|---|---|
| **Clients** | Client register with entity type, tax and VAT details, year end; assignment of staff; **groups** (a family or holding structure), **ownership and director links**, **branches** (offices), an **engagement lifecycle** (onboarding to closed) with readiness checks |
| **Compliance** | A deadline engine for VAT201, EMP201, EMP501, ITR12, ITR14, IRP6 and CIPC returns with weekend and holiday adjustment and 30, 7 and 1 day reminders; TCS PIN and FICA document expiry reminders |
| **Work** | Time recording, recurring service schedules with runs that come due, engagement letters, **financial years** that move OPEN, PREPARED, REVIEWED, SIGNED_OFF with segregation of duties |
| **Billing** | Fee notes (FN-YYYY-NNNNN), payments, ageing and debtors, **group statement**, automatic posting to the practice's ledger with a queue for postings that could not happen; **tax invoices and credit notes**, built but switched off until VAT registration and the rules are confirmed |
| **Books** | A per-client chart of accounts, journals with prepare, review, approve, post and reverse, a trial balance, and **month close and reopen** with a recorded reason |
| **Workpapers** | Folders and versioned files per client and year with a review and sign-off flow, a lock on signed-off files and a full audit log |
| **FICA and risk** | FICA documents with verification and expiry; a **structured FICA risk profile** with PEP checks per linked person; a **suggested risk rating** from the practice's own data; **versioned risk rules** with approval history and a named compliance officer; immutable recorded assessments |
| **Documents** | Document requests to clients; a **checklist** of what a client of that type usually needs, with a one-click request for what is missing |
| **Practice intelligence** | Dashboard, workload and work-in-progress, profitability, a **Needs attention** screen, daily **trends**, and **usage metering** |
| **Client portal** | A separate client login for fee notes, FICA uploads, document requests and deadlines |

The numbers: **151 endpoints** in 19 controllers, **47 documented tables** (23 of them created by the V1081 to V1094 upgrade), **34 permissions**, 7 scheduled jobs, 15 sections in the navigation. See the generated [API reference](04-API-REFERENCE.md), [data model](03-DATA-MODEL.md) and [permission catalogue](05-PERMISSIONS-AND-ACCESS.md).

## 4. What it deliberately does not do

These are not bugs. Each is a decision or a dependency, listed in [12-DECISIONS-AND-OPEN-ITEMS.md](12-DECISIONS-AND-OPEN-ITEMS.md).

| Does not | Why |
|---|---|
| Submit anything to SARS, CIPC or eFiling | It records deadlines and reminds. Filing is done by people outside the system |
| Certify the tax deadline rules | They are built in and **unapproved** until a named tax practitioner approves them |
| Issue VAT tax invoices by default | Off until VAT registration is confirmed, a VAT number is held, a `VAT_INVOICE` rule set is approved and the switch is turned on |
| Post credit notes to the ledger | Needs an accounting decision about reversal accounts |
| Assign a final risk rating | It *suggests*; staff set the rating. Approved weights wait for a named compliance officer |
| Keep a list of high-risk countries | That list belongs to the compliance officer and is part of the approved rules |
| Read inside documents | Matching is by file name and request wording. OCR or AI reading needs a provider, privacy and cost decision |
| Restrict a branch's staff to their own branch | A branch organises clients; visibility follows assignment |
| Bill a group as one customer | A group statement is a view. Each fee note stays with its own client |
| Stop reminders and recurring runs for a paused client | Not built yet |
| Limit, warn or invoice by usage | Metering only; pricing tiers are not final |
| Store ID numbers of directors and shareholders | Names only, to keep personal information out |

## 5. Design principles

1. **Nothing changes for existing users without a decision.** New permissions were granted to the roles that already did the job; new gates default to off; built-in defaults reproduce the old behaviour.
2. **Preparing and approving are different people.** The server enforces it; the screen only reflects it.
3. **The audit trail is data, not logs.** Every approval, override, reopen and review writes an event with who, when and why. Event tables are never edited.
4. **Do not guess on compliance.** Anything that depends on a professional's judgment (tax rules, risk weights, the VAT invoice field list) is versioned and gated on a named approver. Until then the screen says "pending approval".
5. **A suggestion is not a decision.** Risk suggestions, checklist items and attention flags help a person; they never change a rating or block work on their own.
6. **Rules are pure code.** Business rules live in `*Rules` classes with no database, so each is exact and cheap to test.
7. **Least data.** Names only for people who are not clients; PEP and risk data hidden from anyone without the FICA profile permission and absent from the portal.

## 6. Where to go next

| If you want to | Read |
|---|---|
| Understand how it is built | [02-ARCHITECTURE.md](02-ARCHITECTURE.md) |
| See every table | [03-DATA-MODEL.md](03-DATA-MODEL.md) |
| Call the API | [04-API-REFERENCE.md](04-API-REFERENCE.md) |
| Set up roles | [05-PERMISSIONS-AND-ACCESS.md](05-PERMISSIONS-AND-ACCESS.md), [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md) |
| Know exactly what a rule does | [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md) |
| Use the screens | [07-USER-GUIDE.md](07-USER-GUIDE.md) |
| Deploy, schedule, troubleshoot | [08-OPERATIONS-RUNBOOK.md](08-OPERATIONS-RUNBOOK.md) |
| Answer an auditor or the Information Regulator | [09-COMPLIANCE-AND-DATA-PROTECTION.md](09-COMPLIANCE-AND-DATA-PROTECTION.md) |
| Extend it | [11-DEVELOPER-GUIDE.md](11-DEVELOPER-GUIDE.md) |
| See what is still open | [12-DECISIONS-AND-OPEN-ITEMS.md](12-DECISIONS-AND-OPEN-ITEMS.md) |
