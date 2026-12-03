# CRM: architecture

## Where the code lives

| Part | Location |
|---|---|
| Back end | `platform/src/main/java/za/co/handyflow/platform/crm` |
| Migrations | `platform/src/main/resources/db/migration`, files with `crm` in the name plus V7, V92 to V95, V195 to V197, V242 to V245 (full list in [13](13-CHANGELOG.md)) |
| Front end | `handyflow-web/src/pages/customers` (the folder keeps the old name; the module is called CRM) |
| Navigation | `CRM_SECTIONS` in `handyflow-web/src/navigation/moduleSections.ts`, base path `/customers` |
| Routes | `/customers/:section?` for the sections, `/customers/customers/:id/:tab?` for a customer's own page (`App.tsx`) |
| Back-end tests | `platform/src/test/java/za/co/handyflow/platform/crm` |

## Layers

```
api                     26 controllers + CrmModuleGuardConfig
application/internal    services, pure *Rules classes, schedulers, the facade implementation
domain/model            entities and enums
domain/repository       Spring Data repositories
dto                     request and response records
(module root)           CrmFacade, CustomerSummary, CustomerGate, CrmModuleConfig, package-info
```

Three conventions hold the layers together.

1. **Controllers are thin.** They check the permission with `@PreAuthorize`, read the tenant from `TenantContext`, call one service method and wrap the answer in `ApiResponse`. No rule lives in a controller.
2. **Rules are separate from services.** Every rule that can be written without a database is a `final` class with static methods, named `*Rules` (`OpportunityRules`, `MergeRules`, `WebhookRules`, `ErasureRules` and about thirty more). A service loads the facts, asks the rules class, then saves. This is why most of the module is covered by plain unit tests (see [10](10-TESTING.md)).
3. **The public face is `CrmFacade`.** It sits in the module root, not under `application`, on purpose. Its class comment sets the rule: a method may only return a primitive, a `String`, a `UUID`, a shared DTO (`CustomerSummary`) or nothing, so no other module ever holds a CRM entity. `CrmFacadeImpl` in `application/internal` implements it.

## Module boundary

`package-info.java` declares the dependencies the CRM is allowed to have:

```java
@ApplicationModule(allowedDependencies = {"shared", "billing", "notifications", "notifications::*"})
```

Spring Modulith checks this when the application starts and in its verification test, so an import from another module fails the build. Two places need data the CRM may not import, and both use SQL instead:

- **Customer 360** reads the view `customer_360_summary`, which joins in bookings and invoices.
- **The data-subject export** (`PopiaLinkedRecords`) reads `quotes`, `invoices` and `bookings` with one read-only native query, including soft-deleted rows, because a person is entitled to know those exist.

**Who calls the facade.** Fuel, Invoicing, Earthmoving, Creative, Debt collection, Marketing, Compliance services, Bookings and Accounting. What they use it for:

| Method | Purpose |
|---|---|
| `findCustomerById`, `findCustomersByExactName`, `customerExists` | Look a customer up; match a free-text name (more than one result means ambiguous, so the caller must not guess) |
| `findActiveCustomersWithEmail` | List the base for Marketing's contact sync |
| `notifyBookingLinked`, `notifyQuoteLinked`, `notifyInvoiceLinked` | Add an entry to the customer's timeline |
| `logCommunication` | Add an automatic email, call or message to the communication log; best-effort, never throws to the caller |
| `notifyMarketingConsentChanged` | Timeline entry when marketing consent changes |
| `recordMarketingConsentGranted`, `withdrawMarketingConsent` | Write or withdraw a formal consent record whose only purpose is MARKETING |

`CustomerGate.requireNotBlocked(crm, tenant, customerId)` is the one place that refuses new work for a blocked customer. Bookings and Invoicing call it before creating anything. It answers 409 with the code `CUSTOMER_BLOCKED`, and does nothing for an unknown customer, because the caller's own existence check handles that.

## Module entitlement

`CrmModuleGuardConfig` registers one interceptor on `/api/v1/crm/**`. An account without the CRM module is refused on every CRM path, whatever permission the user holds. Before it existed only three controllers checked, so opportunities, webhooks, workflows and the rest answered for any account.

The one path outside it is `POST /api/v1/public/crm/leads`, which has no signed-in user. `LeadCaptureService` checks the module itself, after the key has told it which account the request is for.

## Tenancy

Every CRM table has a `tenant_id`. Repository methods take a `TenantId` and filter on it; services take it from `TenantContext` (set by the security filter from the login). Two places run without a login and therefore set the tenant by hand:

- **Lead capture** looks the account up from the key, sets `TenantContext` for the duration of the call, and restores whatever was there in a `finally`.
- **Schedulers** loop over the tenants found in the `customers` table (`findDistinctActiveTenantIds`) and handle each one separately. The comment in the code explains why: it avoids a dependency on another module's tenant repository. A failure for one tenant is logged and the loop continues.

## A request, end to end

Take "move a lead to WON":

1. The browser sends `PATCH /api/v1/crm/customers/{id}/stage`.
2. The module guard confirms the account has CRM. `@PreAuthorize` confirms `CUSTOMER_UPDATE`.
3. `CustomerController` calls `CustomerService.changeStage`.
4. The service loads the active customer for the tenant, then asks the entity: `Customer.changeStage` refuses a non-lead, refuses WON to LOST without reopening, requires a reason for LOST, and writes a `STAGE_CHANGED` timeline entry.
5. If the stage really changed, the service fires the `STAGE_CHANGED` workflows and publishes a `STAGE_CHANGED` webhook.
6. Publishing writes a row into `crm_webhook_outbox` **in the same database transaction**. If the change is rolled back, no message exists. If it commits, an after-commit hook wakes the dispatcher so the message goes out within moments.
7. The response carries the new stage.

## Concurrency

- **Optimistic locking.** Customers, contacts and consent records have a `version` column from their first migrations; V1019 added one to opportunities, webhooks, workflows and campaigns. A stale save is refused with 409 and "This record was updated by someone else, please reload and try again".
- **Round-robin routing** takes a row lock on the rules so two leads arriving together cannot receive the same person's turn (`CrmRoutingLockWiringTest` covers it).
- **Outbox claim** uses `FOR UPDATE SKIP LOCKED` and a two-minute lease, so two servers never send the same message.
- **Scheduled jobs** use `SchedulerLease.runExclusively` (a row in `scheduler_locks`, claimed with an atomic upsert on the database clock). A job that dies mid-run can be taken over once the lease's maximum hold elapses.

## Background work

| Job | When (Africa/Johannesburg) | Lease name | What it does |
|---|---|---|---|
| `CustomerInactivityScheduler` | 02:00 daily | `crm-inactivity-sweep` | Marks an ACTIVE record INACTIVE when it is over 90 days old and has had no booking (by booking date) and no invoice (other than draft or cancelled) in that time. The query has no type filter, so leads are included |
| `CustomerRetentionScheduler.reviewExpiredRetentionRecords` | 03:00 daily | `crm-retention-review` | Flags customers whose consent retention has passed; timeline entry and email |
| `CustomerRetentionScheduler.sendExpiringSoonReminders` | 03:30 daily | `crm-consent-expiry-reminders` | Warns 30 days before a retention date |
| `CrmReportScheduler` | 06:15 daily | `crm-report-digest` | Sends scheduled report emails that are due |
| `CrmJourneyScheduler` | 06:45 daily | `crm-journey-sweep` | Runs the journey steps now due for campaign members |
| `CustomerFollowUpReminderScheduler` | 07:00 daily | `crm-followup-reminders` | Emails the assignee of follow-ups due |
| `CrmTaskEscalationScheduler` | 07:30 daily | `crm-task-escalation` | Escalates tasks three days late, after the 07:00 reminders |
| `WebhookDispatcher` | every 15 s (first run after 45 s), and woken after a commit | none; a row-level claim | Sends and retries webhook messages |

The two webhook timings are configurable with `handyflow.crm.webhook-sync-ms` (default 15000) and `handyflow.crm.webhook-initial-ms` (default 45000).

**Asynchronous import.** `CrmModuleConfig` turns on `@EnableAsync` and `@EnableScheduling` for the module and defines the pool `crmTaskExecutor`: 2 core threads, 4 at most, a queue of 20, thread names `crm-async-`, and a 30-second graceful shutdown. When all four threads are busy and the queue of 20 is full, a further import is refused rather than creating more threads. An import returns a job at once and the screen polls it.

## Front end

`CrmPage` reads the section from the address and lazy-loads one panel per section (dashboard, customers, pipeline, opportunities, groups, rules, automation, reports, audit, integrations, campaigns, tasks, forecast, team, segments, fields, duplicates, funnel). A customer opens on its own page with seven tabs: Overview, Contacts, Opportunities, Group, Follow-ups, Communications, Consent. The tab is part of the address, so a link opens the right tab.

Each screen follows one pattern: a `*.logic.ts` file holds the pure helpers (labels, validation, wording, sorting) and has its own vitest file; the `*.tsx` file does the fetching with TanStack Query and the drawing. The sections that need a permission (Integrations and Audit) are hidden in the navigation unless the user holds `CRM_INTEGRATIONS` or `CRM_AUDIT_READ`.

Links in CRM emails and notifications come from `CrmLinks` (the customer link is `/customers/customers?open=<id>`), so the wording of a link is in one place.

## Known structural debts

None of these break anything today; they are the places a change is most likely to be awkward.

| Debt | Why it matters |
|---|---|
| `CustomerService` is 758 lines and `CustomerImportService` 448 | The two biggest classes; new customer rules should go into a `*Rules` class, not into them |
| `CustomerCommunication` (the entity and its two enums) lives in `application/internal`, not `domain/model` | Inconsistent with every other entity; moving it needs care because the facade refers to it |
| Several services mark collaborators `@Autowired(required = false)` | Added so older constructors and tests did not change. It hides a missing bean until runtime: a missing `SchedulerLease` means a job simply runs on every server |
| `crmApi.ts` re-exports helpers from the Fleet screens (`../fleet/apiShape`) | A cross-screen dependency in the wrong direction; the helpers belong in a shared folder |
| The comment in `CustomerInactivityScheduler` still suggests replacing `@Scheduled` for several servers | Out of date: the job already takes the lease. Safe to delete the comment |
| Webhook outbox and the audit export use `JdbcTemplate` and hand-written SQL | Fine, but the SQL is not checked at start-up; a column rename breaks it at runtime, not at boot |
| The module is named CRM but the front-end folder and route are `customers` | Easy to search the wrong word |
