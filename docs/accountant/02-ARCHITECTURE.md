# Accountant: architecture

How the module is built and why, for someone who has to change it.

## 1. Where it sits

HandyFlow is a Spring Boot 3.4.5 / Java 21 backend (`platform/`) organised as a **Spring Modulith** application, with a React and TypeScript single-page frontend (`handyflow-web/`) built with Vite. PostgreSQL 16 holds the data; Flyway owns the schema.

```
                  +-----------------------------+
 Browser  ------> |  handyflow-web (React/Vite) |
 (staff)          |  /accountant ...            |
                  +--------------+--------------+
                                 | JSON over HTTPS, JWT bearer token
 Browser  --------------------+  v
 (client portal)              |  +---------------------------------------------------+
                              +->|  platform (Spring Boot, one Modulith app)          |
                                 |                                                   |
                                 |  security filters --> TenantContext               |
                                 |        |                                          |
                                 |  accountant module                                |
                                 |    api  ->  application.internal  ->  domain      |
                                 |                    |                              |
                                 |      depends only on:  shared, accounting         |
                                 +--------------------+------------------------------+
                                                      |
                                              PostgreSQL 16 (Flyway)
```

The module declares its allowed dependencies in `package-info.java`:

```java
@ApplicationModule(allowedDependencies = {"shared", "accounting", "accounting::*"})
```

`ArchitectureVerificationTest` runs Spring Modulith's verification and fails if the module reaches into any other module. It may use **`shared`** (tenant types, `ApiResponse`, `HandyFlowException`, email, templates) and **`accounting`** (the practice's own general ledger, used to post fee notes and payments). Since patch 0381 it may also use **`identity`** for one thing only: `TenantFacade`, which supplies the logo, brand colour, bank details and payment terms printed on documents. Everything else it needs (user lookups, document storage, permissions) is reached through SQL on shared tables or the shared types, not by importing another module's classes.

## 2. Package layout

```
za.co.handyflow.platform.accountant
  api/                  19 controllers. Thin: map HTTP to a service call, add @PreAuthorize and @Operation
  application/internal/ Services, pure *Rules classes, schedulers, the posting service, the PDF generator
  domain/model/         17 JPA entities (the original module) -- newer tables are read and written with SQL
  dto/                  Request and response records
  config/               ClientAccessConfig (the per-client access interceptor)
  package-info.java     The Modulith module declaration
```

### 2.1 Three kinds of class in `application/internal`

| Kind | Naming | Properties | Example |
|---|---|---|---|
| **Rules** | `*Rules` | Static methods, no Spring, no database, no clock (the date is passed in). Return a decision or a problem string | `ClientRiskRules`, `PeriodCloseRules`, `TaxInvoiceRules` |
| **Service** | `*Service` | `@Service`, `JdbcTemplate` (or repositories), `@Transactional`. Loads the facts, asks the Rules, writes the result and an event | `RiskRuleService`, `ClientLifecycleService` |
| **Scheduler** | `*Scheduler` | `@Scheduled`, calls a service for every practice, isolates a failure per practice | `UsageSnapshotScheduler` |

**Why Rules are separate:** each business rule becomes a function of its inputs, so the test is a few lines with exact expected values and runs in milliseconds with no Mockito. The service is left with the plumbing. When a rule changes, one class and one test change.

### 2.2 JPA versus SQL

The original module (V58) uses JPA entities and Spring Data repositories. Everything added from V1085 onwards uses `JdbcTemplate` with SQL. This was deliberate for the upgrade: no new `@Entity` meant no Hibernate `validate` risk against a new table, and the SQL is explicit about tenant filters. Both styles coexist; the rule of thumb for a change is "follow the style of the file you are in".

## 3. A request, end to end

```
HTTP GET /api/v1/accountant/clients/{id}/fica-profile
  |
  1. Security filter chain          JwtAuthFilter validates the JWT, builds the Authentication with the role's
                                    authorities, and sets TenantContext (tenant id, user id)
  2. RateLimitFilter                limits only the two public portal auth paths
  3. ClientAccessConfig interceptor URL contains /clients/{id}  ->  ClientAccessService.require(tenant, id)
                                    403 CLIENT_NOT_ASSIGNED unless ACCOUNTANT_ALL_CLIENTS or assigned
  4. @PreAuthorize on the method    hasAuthority('ACCOUNTANT_FICA_PROFILE_READ')   -> 403 if missing
  5. Controller                     reads TenantContext, calls the service
  6. Service                        SQL (always WHERE tenant_id = ?), asks the Rules, returns a record
  7. Controller                     wraps in ApiResponse<T>
  8. Exceptions                     HandyFlowException(message, HttpStatus, code) -> JSON error with the code
```

Rules that follow from this flow:

- **Tenant id always comes from `TenantContext`**, never from the request body or URL.
- **Every SQL statement filters on `tenant_id`.** There is no row-level security in the database; the application is the enforcement point.
- **Permission is checked at the endpoint, client access at the interceptor and again in the service** for anything that names a client some other way.
- **Never trust a hidden button.** The screen hides what the caller cannot do; the server still refuses it.

## 4. Cross-cutting pieces

| Concern | How it is done |
|---|---|
| **Multi-tenancy** | `TenantId` value object, `TenantContext.getTenantIdAsObject()` and `getCurrentUserId()` |
| **Errors** | `HandyFlowException(message, HttpStatus, code)`; `ResourceNotFoundException(resourceName, identifier)` takes **two** arguments |
| **Responses** | `ApiResponse<T>` wrapper everywhere |
| **Email** | `EmailService` and `EmailTemplates` (shared). Used for deadline, TCS PIN and FICA expiry reminders and document requests |
| **Document storage** | The shared `DocumentStore` (database provider in dev, 20 MB limit). Workpaper files, FICA documents and portal uploads |
| **Ledger posting** | `AccountantPostingService` posts fee notes and payments through the Accounting module with an idempotency key; failures are queued in `acc_posting_failures` |
| **Numbering** | Dedicated sequence tables with an atomic `UPDATE ... RETURNING`, never `COUNT(*) + 1` |
| **Time zone** | Every schedule runs in `Africa/Johannesburg` |
| **Module entitlement** | `ModuleEntitlementPaths` maps `/api/v1/accountant/` to the module `accountant`, which is in its `REPORT_ONLY` set (the module has no catalogue row, so it is not enforced); `/api/v1/accountant/portal/` is excluded |
| **Rate limiting** | `RateLimitFilter`: portal registration 5 per hour, portal login 10 per 10 minutes |
| **Beans** | Spring names a bean after its class, so a class that shares a name with another module's must carry an explicit name. `BeanNameClashTest` enforces it |
| **IAM** | Permissions are rows in `permissions` with metadata (module, resource, verb, sensitivity). The IAM manifests in `docs/iam/` list what Owner and Administrator receive |

## 5. Data flow for the money

```
 time entries ---billed--> fee note (DRAFT -> SENT) ----------------------> acc_journal_entries (via AccountantPostingService)
                               |                                              receivable / revenue / VAT output
                               |  can fail: missing account or bank link
                               +-----------------> acc_posting_failures  (queue, with plain reason; badge on screen)
                               |
 payment received --records--> acc_payments_received ----> acc_journal_entries (bank / receivable), key = payment id
                               |
 tax invoice (optional) <------+ issued from the fee note when the gate is open; does NOT post again
 credit note (optional) -> recorded and numbered; NOT posted yet
```

A fee note is **issued even if its posting is queued**. That is deliberate: the practice must be able to bill, and the queue makes the gap visible rather than blocking work.

## 6. The scheduled jobs

Seven `@Scheduled` methods in four classes, all in `Africa/Johannesburg`. Full table in [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md#17-scheduled-jobs). They are staggered by 15 minutes or less so they do not all start at the same instant. **None of the accountant jobs take a lock.** The shared `SchedulerLease` (a database lease in `scheduler_locks`, already used by the projects and CRM jobs) exists but the accountant schedulers do not call it. With more than one platform instance, every reminder email and every run would happen once per instance, and the usage and attention snapshots would each be written more than once (the snapshots upsert, so they stay correct; the emails do not). **Run exactly one instance, or wrap each job in `SchedulerLease.runExclusively` first.** This is listed as an open item.

## 7. Frontend

```
handyflow-web/src
  navigation/moduleSections.ts       ACCOUNTANT_SECTIONS: 4 groups, 15 sections (id, label, icon, optional permission)
  pages/accountant/
    AccountantPage.tsx               Reads the section from the route, renders the matching *Tab; the practice setup dialog
    *Tab.tsx                         One screen per section
    Client*Panel.tsx                 Panels in the client workspace (ClientsTab): lifecycle, FICA profile, checklist, sign-off, letters, links, tax documents, months
    *.logic.ts (+ .test.ts)          Pure helpers behind a screen: formatting, labels, derived flags. Tested without a browser
    ui.tsx                           Shared look: card, field, button variants, table, notice, labelled Field, Loading, TableWrap
  styles/accountant.css              Scoped under .hf-acc: focus rings, disabled states, table hover, responsive grids, reduced motion
  components/ui                      Shared Chip, StatTile, EmptyState, PageHeader
  components/shell/SectionedModulePage.tsx   The section frame (adds the hf-acc class for this module)
```

Conventions:

- **Data**: `@tanstack/react-query` with `apiClient`; the API wraps data as `{ data: ... }` so screens use `r.data?.data ?? r.data`. Query keys are `["acc-...", ...]`.
- **Permissions**: `usePermission(name)` hides sections and buttons (`usePermissions([...], 'any' | 'all')` for several). Always check the replacement permission. While the legacy permissions still exist, existing screens accept the legacy one as an `or` alongside it, never alone; `legacyPermissionUse.test.ts` enforces this. New screens check only the new permission.
- **Logic out of components**: anything that is a decision or a format goes in `*.logic.ts` with a test.
- **Types**: Vite 8 rejects type-only names imported as values. Always `import { type X }` for interfaces and type aliases, otherwise the screen fails to load at runtime even though `tsc` passes. This broke the Usage screen once.
- **Styling**: use `ui.tsx` and the `.hf-acc` classes. Do not add new inline colours; use theme tokens so dark mode follows. The older screens (Clients, Deadlines, Time, Billing, Journals, Workpapers) keep their original denser style and have not been migrated.

## 8. Decisions that shape the design

| Decision | Reason |
|---|---|
| Gates default to off | Tax invoices, tax rule use, legacy removal and risk-rule approval all need a human decision first; shipping them off means deploying the code changes nothing |
| Approved versions are immutable; changes are new versions | Past assessments and past dates must stay explainable against the rules in force at the time |
| Database triggers for the few rows that must never change | An application bug cannot rewrite an issued tax invoice or a recorded assessment |
| Retiring legacy permissions is a script, not a migration | It depends on each practice's real roles; a migration cannot reason about that safely |
| Names only for non-client people | Keep personal information out of tables that do not need it |
| Practice-wide trends only for people who see all clients | A restricted user must not be able to infer figures for clients they cannot see |
| No lock on the scheduled jobs | Simplicity now; `SchedulerLease` is the first thing to add before running more than one instance |

## 9. Known structural debts

- Two coding styles (JPA and SQL) in one module.
- `AccountantController` has 48 endpoints and `AccountantService` is large; splitting by area (clients, billing, journals) is the natural refactor, kept out of the upgrade to avoid mixing structure changes with behaviour changes.
- The older screens use a different visual density from the polished ones.
- No integration tests that boot the app against a database (see [10-TESTING.md](10-TESTING.md#7-gaps-worth-closing)).
