# CRM: overview

## What it is

The CRM module is where a business keeps its customers and the people who might become customers. One record, called a **customer**, is either a **lead** (someone who has not bought yet, moving through a pipeline) or a **customer** (someone who has). The same record carries on from lead to customer; nothing is copied.

Around that record the module keeps everything a salesperson needs: the people at the company (contacts), a timeline of what happened, a log of calls and emails, follow-up tasks, deals (opportunities), tags, custom fields the business defined itself, and a view of the bookings, quotes and invoices other modules have raised for them.

On top of that sit tools for working in volume: import and export, bulk changes, duplicate finding and merging, saved segments, campaigns with timed steps, scoring and routing of new leads, workflows, scheduled report emails, sales targets, and an audit log.

The last group is about holding other people's information lawfully: consent records, a retention review that runs every night, a data-subject export, and an erasure that wipes personal details while keeping the invoices that point at them. These are the POPIA tools (see [09](09-COMPLIANCE-AND-DATA-PROTECTION.md)).

## Who uses it

| Person | What they do here | Permissions that matter |
|---|---|---|
| Salesperson | Works their own leads and customers, moves leads through the pipeline, logs calls, sets follow-ups, keeps deals up to date | `CUSTOMER_READ`, `CUSTOMER_CREATE`, `CUSTOMER_UPDATE` |
| Sales manager | Sees everyone's pipeline, reassigns owners, sets targets, reads the funnel and forecast, manages segments and campaigns | the above, plus `CRM_TARGETS_MANAGE` |
| CRM administrator | Defines custom fields, scoring, routing and workflows | `CRM_ADMIN` |
| Integrations owner | Connects the website form and outgoing webhooks | `CRM_INTEGRATIONS` |
| Data owner | Exports data, merges duplicates, deletes and restores, reads the audit log | `CUSTOMER_EXPORT`, `CUSTOMER_MERGE`, `CUSTOMER_DELETE`, `CRM_AUDIT_READ` |
| Information officer | Answers data-subject requests and erases personal data | `POPIA_EXPORT`, `POPIA_ERASE` |
| Other modules | Look a customer up, log an automatic communication, add an entry to the timeline | no person; they use `CrmFacade` |

The full list, with the sensitivity of each permission, is in [05](05-PERMISSIONS-AND-ACCESS.md).

## What it does

| Area | What you can do | Where it is described |
|---|---|---|
| Customers and leads | Create, edit, tag, assign an owner, record a deal value and expected close date, block a customer, delete and restore | [06 section 1](06-BUSINESS-RULES.md#1-customers-and-leads) |
| Pipeline | Move a lead NEW, CONTACTED, QUALIFIED, WON or LOST; record why it was lost; convert a won lead to a customer, and undo that | [06 section 2](06-BUSINESS-RULES.md#2-the-lead-pipeline) |
| Contacts, communications, follow-ups | People at the company, a log of calls and emails, tasks with a due date, priority and outcome | [06 section 4](06-BUSINESS-RULES.md#4-contacts-communications-and-follow-ups) |
| Opportunities | Many deals per company, each with its own stage, amount, expected close date and lost reason; a weighted forecast | [06 section 3](06-BUSINESS-RULES.md#3-opportunities) |
| Company groups | Put a company under another, up to five levels | [06 section 5](06-BUSINESS-RULES.md#5-company-groups) |
| Duplicates and merging | Find look-alike records; merge two into one with a field-by-field choice | [06 section 6](06-BUSINESS-RULES.md#6-duplicates-and-merging) |
| Import and export | CSV or Excel in; CSV out, with formulas defused; every export logged | [15](15-INTEGRATIONS-GUIDE.md#import-and-export-files) |
| Segments | Saved lists defined by conditions, worked out when read | [16](16-AUTOMATION-GUIDE.md#segments) |
| Custom fields | Eight kinds of field the account defines for its own customers | [06 section 8](06-BUSINESS-RULES.md#8-custom-fields) |
| Lead capture | A public endpoint a website form posts to, authorised by a key | [15](15-INTEGRATIONS-GUIDE.md#lead-capture) |
| Scoring and routing | Points for leads that fit; round-robin hand-out of unowned leads | [16](16-AUTOMATION-GUIDE.md#scoring-and-routing) |
| Workflows | "When X happens, do Y" | [16](16-AUTOMATION-GUIDE.md#workflows) |
| Campaigns | A named list of people with a goal and a timed journey of internal steps | [16](16-AUTOMATION-GUIDE.md#campaigns-and-journeys) |
| Webhooks | Signed messages to other systems, saved in an outbox and retried | [15](15-INTEGRATIONS-GUIDE.md#webhooks) |
| Reports | Funnel, sources, lost reasons, forecast, team targets, scheduled report emails | [16](16-AUTOMATION-GUIDE.md#reports-and-targets) |
| Audit | A log of who changed what, searchable and exportable | [06 section 14](06-BUSINESS-RULES.md#14-audit-log) |
| POPIA | Consent records, retention review, data-subject export, erasure | [09](09-COMPLIANCE-AND-DATA-PROTECTION.md) |

## What it deliberately does not do

These are choices visible in the code, not gaps nobody noticed.

- **It does not email or message a lead or customer on its own.** A journey step or workflow can create a task, add a tag, assign an owner or notify the owner. None of the four actions sends anything to the customer. Marketing email belongs to the Marketing module, which reads customers through `CrmFacade`.
- **It does not decide a lead is lost, won or inactive from a score.** A score and its band (cold, warm, hot) are shown to help someone choose whom to call; nothing moves a lead because of one.
- **It does not delete personal data on a timer.** The nightly retention review only flags a customer whose consent record has passed its retention date, and tells people. A person decides whether to extend retention or erase. Deleting a customer only hides the record.
- **It does not move bookings, quotes or invoices when it merges two customers.** A merge is refused while the record being removed has any of them linked. The person keeps that record and merges the other into it instead.
- **It does not follow redirects or call private addresses from a webhook.** See [15](15-INTEGRATIONS-GUIDE.md#what-a-webhook-will-refuse).
- **It does not limit what a user sees by ownership unless asked.** Having `CUSTOMER_READ` shows every customer in the account; "mine" is a filter the person turns on. If a business needs "see only your own customers" as a hard rule, that does not exist yet (see [12](12-DECISIONS-AND-OPEN-ITEMS.md)).

## Where it sits among the other modules

The CRM is a small, central module. Other modules depend on it, it depends on very few.

- **Depends on:** `shared`, `billing` (the module entitlement check) and `notifications`, as declared in the module's `package-info.java`. Nothing else is allowed.
- **Depended on by:** Fuel, Invoicing, Earthmoving, Creative, Debt collection, Marketing, Compliance services, Bookings and Accounting use `CrmFacade` to look a customer up, check one exists or write to its timeline. Bookings and Invoicing also call `CustomerGate` to refuse new work for a blocked customer.
- **Reads without depending:** the Customer 360 view and the data-subject export read quotes, invoices and bookings through SQL, because the CRM may not import those modules.

[02 Architecture](02-ARCHITECTURE.md) explains how that boundary is kept.

## Status of the module

The module is feature-rich and has been through several rounds of hardening (permission split V1018, optimistic locking V1019, erasure V1020, encrypted webhook secrets V1021, search indexes V1022, webhook outbox V1023). What is open is listed in [12](12-DECISIONS-AND-OPEN-ITEMS.md); the main ones are no ownership-only visibility, no automatic purge of expired consent data, and a retention review that depends on someone acting on an email.
