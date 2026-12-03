# CRM: permissions and access

Who may do what in the CRM, how the permissions came to be, and what they do **not** cover.

## The layers of access

A request has to pass four checks, in this order.

1. **Signed in.** Every CRM path except the public lead capture endpoint needs a login.
2. **Module entitlement.** `CrmModuleGuardConfig` refuses any `/api/v1/crm/**` request from an account that does not have the CRM module.
3. **Permission.** `@PreAuthorize` on the endpoint names one authority (or two, joined by "or" in a few places).
4. **State of the record.** A rule in the service may still refuse: a blocked customer, an erased one, a record someone else changed first.

There is no fifth check on **whose** record it is. See [what permissions do not cover](#what-permissions-do-not-cover).

## Permission catalogue

> **Generated** from the migrations and the controllers by `docs/crm/tools/generate-reference.py`. The last column counts the endpoints that name the permission. Do not edit between the markers.

<!--GEN:PERMISSIONS-->
| Permission | Action | Sensitivity | What it allows | Endpoints |
|---|---|---|---|---|
| `CRM_ADMIN` | admin | sensitive | Manage CRM custom fields, scoring and routing rules and workflows | 13 |
| `CRM_AUDIT_READ` | read | sensitive | Read the CRM audit log | 2 |
| `CRM_INTEGRATIONS` | manage | sensitive | Manage CRM webhooks and lead-capture API keys (they send lead data out or let outsiders create leads) | 12 |
| `CRM_TARGETS_MANAGE` | manage | normal | Set and clear CRM sales targets | 2 |
| `CUSTOMER_CREATE` | create | normal | Create customers | 3 |
| `CUSTOMER_DELETE` | delete | sensitive | Delete customers | 5 |
| `CUSTOMER_EXPORT` | export | sensitive | Download customer data as CSV (every export is written to the CRM audit log) | 4 |
| `CUSTOMER_MERGE` | merge | sensitive | Merge two customer records into one | 1 |
| `CUSTOMER_READ` | read | normal | View customers | 40 |
| `CUSTOMER_UPDATE` | update | normal | Update customers | 45 |
| `POPIA_ERASE` | erase | sensitive | Erase a customer's personal data under POPIA (cannot be undone) | 1 |
| `POPIA_EXPORT` | export | sensitive | Export full POPIA data subject history, including internal user IDs of who accessed/modified the record | 2 |
<!--/GEN:PERMISSIONS-->

Eight of the twelve are marked sensitive (`CRM_ADMIN`, `CRM_AUDIT_READ`, `CRM_INTEGRATIONS`, `CUSTOMER_DELETE`, `CUSTOMER_EXPORT`, `CUSTOMER_MERGE`, `POPIA_ERASE`, `POPIA_EXPORT`) and four normal. None is marked "requires a second person", and every one is grantable by an `ADMIN` only. The metadata comes from V590 and the migrations that added each permission.

## What each permission opens

| Permission | Opens |
|---|---|
| `CUSTOMER_READ` | Every list and read: customers, the pipeline board, the timeline, Customer 360, duplicates, tags, contacts' data inside a customer, opportunities and their summary, segments and their members, campaigns and their people, rules, workflows and their runs, reports, targets, report schedules, the task queue, custom field definitions, the profile PDF, the merge preview |
| `CUSTOMER_CREATE` | Create a customer or lead; start an import |
| `CUSTOMER_UPDATE` | The largest group (45 endpoints). Edit a customer; tags; owner; deal; stage; convert and undo; notes; bulk change; dismiss a duplicate; contacts; communications; follow-ups and the task queue changes; **opportunities, segments, campaigns and scheduled reports** (create, edit, delete); consent record, withdraw and review |
| `CUSTOMER_DELETE` | Delete and restore a customer, bulk delete, the list of deleted customers, and the "export all including deleted" file |
| `CUSTOMER_EXPORT` | The customer CSV (active, and the filtered file), the opportunity CSV and a segment's CSV. Every export writes a line to the audit log |
| `CUSTOMER_MERGE` | Merge two customers into one. (The merge preview needs only `CUSTOMER_READ`.) |
| `CRM_ADMIN` | Custom field definitions; scoring rules; routing rules and running routing; workflows |
| `CRM_INTEGRATIONS` | Webhooks (add, change, delete, rotate secret, test, delivery log, failed messages, resend) and lead capture keys (add, list, revoke). The Integrations section is hidden from anyone without it |
| `CRM_AUDIT_READ` | Search the audit log and export it. The Audit section is hidden from anyone without it |
| `CRM_TARGETS_MANAGE` | Set and clear sales targets. Reading targets needs only `CUSTOMER_READ` |
| `POPIA_EXPORT` | The data-subject export, as data and as a PDF |
| `POPIA_ERASE` | Erase a customer's personal data. Irreversible |

## How the permissions came to be

The module started with four permissions (`CUSTOMER_READ`, `_CREATE`, `_UPDATE`, `_DELETE`, from V4). Each later split took something away from a group that was too broad.

| Migration | Added | Who received it |
|---|---|---|
| V245 | `POPIA_EXPORT` | Roles that held `CUSTOMER_DELETE`, and each account's `ADMIN` |
| V1017 | `CUSTOMER_EXPORT` | Roles holding `SETTINGS_MANAGE` or `CUSTOMER_DELETE`, and each `ADMIN`. A role that only held `CUSTOMER_READ` **stopped** being able to download customer data |
| V1018 | `CRM_ADMIN`, `CRM_INTEGRATIONS`, `CRM_AUDIT_READ`, `CRM_TARGETS_MANAGE`, `CUSTOMER_MERGE` | Roles holding `SETTINGS_MANAGE` or `CUSTOMER_DELETE`, and each `ADMIN`. A role that held only `CUSTOMER_UPDATE` keeps editing customers, contacts, opportunities and tasks, and **lost** these five |
| V1020 | `POPIA_ERASE` | Each account's `ADMIN` only |

Before V1018, `CUSTOMER_UPDATE` was enough to create a webhook that sends lead data to any address, mint an API key, change routing, read the audit log, set sales targets and merge customers. That is why those became separate permissions.

**For an account that was set up before these migrations**, run [`check-crm-permissions.sql`](check-crm-permissions.sql) (read-only) to see which roles hold which CRM permission today, and which roles can edit customers but not use a tool they may have relied on.

## What permissions do not cover

These are facts about the current code. Some are open items in [12](12-DECISIONS-AND-OPEN-ITEMS.md).

| Gap | Detail |
|---|---|
| **No ownership-only visibility** | `CUSTOMER_READ` shows every customer in the account. The list has a "mine" filter, but it is a convenience the person switches on; it shows records owned by the person **or by nobody**. The API accepts `ownerId` and `unowned` filters from any reader. A business that needs "a salesperson sees only their own customers" cannot configure that today |
| **`CUSTOMER_UPDATE` covers a lot** | Whoever can edit a customer can also delete a segment or campaign, delete an opportunity, schedule a report email to up to 20 colleagues, and record or withdraw consent |
| **Reads of rules are open** | Scoring, routing and workflow definitions can be read with `CUSTOMER_READ`; only changes need `CRM_ADMIN` |
| **Blocked is not a permission** | A blocked customer is refused new quotes, invoices and bookings by `CustomerGate` for everyone, whatever they hold. Unblocking is an ordinary edit |
| **No second person** | No CRM action asks for a second person to approve it, including erasure and merge |
| **API keys are not users** | A lead capture key can do one thing, create a lead for its account. It carries no permissions and cannot read anything |
| **Other modules** | Fuel, Invoicing, Creative and others reach customers through `CrmFacade` from their own services. The permissions on this page govern the CRM's own endpoints; they do not decide what those modules show |

## Suggested starting roles

These are suggestions to build roles from; they are **not** seeded by any migration, unlike the role templates some other modules ship.

| Role | Give | Why |
|---|---|---|
| Salesperson | `CUSTOMER_READ`, `CUSTOMER_CREATE`, `CUSTOMER_UPDATE` | Works leads, contacts, opportunities and follow-ups. Cannot export, delete, merge or change rules |
| Sales manager | the salesperson set, plus `CUSTOMER_EXPORT`, `CUSTOMER_MERGE`, `CRM_TARGETS_MANAGE` | Reports, targets and tidying duplicates |
| CRM administrator | the manager set, plus `CRM_ADMIN`, `CRM_AUDIT_READ`, `CUSTOMER_DELETE` | Sets up fields, scoring, routing and workflows; can delete and restore |
| Integrations owner | `CUSTOMER_READ`, `CRM_INTEGRATIONS` | Connects forms and webhooks and nothing else. Treat this as sensitive: a webhook sends customer details outside the system |
| Information officer | `CUSTOMER_READ`, `POPIA_EXPORT`, `POPIA_ERASE`, `CRM_AUDIT_READ` | Answers data-subject requests. `POPIA_ERASE` is the most destructive permission in the module |
| Read-only (for example finance, who need to look a customer up) | `CUSTOMER_READ` | Sees everything, changes nothing, exports nothing |

Keep `POPIA_ERASE` with as few people as possible, and review who holds `CRM_INTEGRATIONS` and `CUSTOMER_EXPORT` as often as you review who may leave with the customer list.

## The public endpoint

`POST /api/v1/public/crm/leads` is the only unauthenticated CRM path. It is open in the security configuration, rate limited by the `crm:lead-capture` rule (60 requests per 60 seconds, counted per client IP address), and authorised by an `X-Crm-Key` header holding a lead capture key. Everything about keys is in [15](15-INTEGRATIONS-GUIDE.md#lead-capture).
