# Desk architecture

For developers. Written from the source on 2026-12-02.

## 1. Where Desk sits

HandyFlow's backend (`platform/`) is a Spring Boot 3.4 **Modulith**: one deployable, split into modules with declared dependencies that Spring Modulith checks. Desk is the package `za.co.handyflow.platform.desk`, plus a small neighbour `desk.usage` for plan meters. The frontend is a React and TypeScript app (`handyflow-web/`) with Desk under `src/pages/desk/`.

`desk/package-info.java` declares what Desk may depend on:

```
@ApplicationModule(allowedDependencies = {"shared", "audittrail", "audittrail::*", "documents", "documents::*", "usage"})
```

| Depends on | Why |
|---|---|
| `shared` | `TenantContext`, `HandyFlowException`, `ApiResponse`, `EmailService` |
| `audittrail` | audit entries for create, assign, status, settings and so on |
| `documents` | the platform file store and malware scanner behind attachments |
| `usage` | shared usage events and limits behind the plan meters |

Desk does **not** depend on CRM, HR, Fleet and the others. The only reference to another module's data is `customer_id` on a ticket, checked against the company's customers. Other modules reach Desk through two public interfaces:

| Interface | Used by | Purpose |
|---|---|---|
| `DeskPlatformFacade` (in `desk`) | the admin module's support inbox | Narrow, read-mostly access to INTERNAL, non-confidential tickets for HandyFlow staff (see SECURITY-AND-PRIVACY section 6) |
| `DeskUsageFacade` (in `desk.usage`) | Desk services, plan screens | Meters, caps, `requireFeature` |
| `DeskFacade` (in `desk.application`) | nobody now | `checkSlaBreaches()`; the billing scheduler used to call it, and the sweep moved to `DeskScheduler`, so this class is left over and could be removed |

## 2. Layout of the module

```
desk/
  api/                 controllers: DeskController (tickets, setup, portal), DeskRecordController,
                       DeskReportController, DeskAutomationController
  application/internal/ services and the scheduler (one service per capability)
  domain/model/        entities, and PURE rule classes (no Spring, no database)
  domain/repository/   Spring Data repositories (tickets, comments, categories, SLA policies)
  dto/                 request and response records
  DeskPlatformFacade   public interface for the admin inbox
desk/usage/            DeskUsageFacade, DeskUsageService, DeskUsageRules
```

### Services

| Service | Responsibility |
|---|---|
| `DeskService` (largest, about 1,300 lines) | tickets, comments, status, assignment, SLA arithmetic and sweep, settings, calendar, priority matrix, escalation rules, emails, public intake, reopening and follow-ups, numbering, summary |
| `DeskAccessService` | teams, confidential marking, access list, access log; the visibility decisions for staff routes |
| `DeskCatalogueService` | catalogue items, request raising, approvals |
| `DeskAttachmentService` | upload gate, storage, sharing, download, scan |
| `DeskKbService` | articles, status moves, search, suggestions, feedback |
| `DeskCsatService` | ratings and the 30-day summary |
| `DeskInboundEmailService` | receives provider callbacks, finds the ticket by token, strips quotes, de-duplicates by message id, hands the text to the same reply path as the portal |
| `DeskRecordService` | problems, changes, major incidents, links, timeline, approval |
| `DeskReportService` | report queries and CSV |
| `DeskAutomationService`, `DeskAutomationListener`, `DeskAutomationEvent` | rule storage, matching and running |
| `DeskPlatformService` | implements `DeskPlatformFacade` |
| `DeskScheduler` | the hourly SLA sweep (`@Scheduled`, cron `0 0 * * * *`, zone Africa/Johannesburg) |
| `PublicTicketIntake` | sanitises anonymous submissions (pure helper) |
| `DeskAccess` | the caller's identity and permissions as the services see them |

### The pure rule classes (`domain/model`)

These hold the rules that matter and are the best-tested part of the module. Each has a test of the same name. They take plain values in and return plain values out, which is why the author could compile and run them without Spring.

`DeskStatusRules`, `DeskPriorityMatrix`, `DeskBusinessTime`, `DeskSlaWarnings`, `DeskTicketNumbers`, `DeskReopenRules`, `DeskFollowUps`, `DeskVisibility`, `DeskVisibilitySql`, `DeskAttachmentRules`, `DeskCatalogueForm`, `DeskKbRules`, `DeskCsatRules`, `DeskInboundEmail`, `DeskRecordRules`, `DeskReportRules`, `DeskAutomationRules`, `DeskCategoryRules`, `DeskProfiles`, and `DeskUsageRules` in `desk.usage`.

## 3. Request flow

```
Browser ──> Spring Security (JWT) ──> RateLimitFilter (public paths) ──> Controller (@PreAuthorize)
        ──> Service (@Transactional) ──> Repository / JDBC ──> PostgreSQL
                      │
                      ├─> AuditTrailFacade (audit entries)
                      ├─> EmailService (after the data change)
                      └─> ApplicationEventPublisher ──(AFTER_COMMIT)──> DeskAutomationListener
```

- **Tenancy.** Every call reads the company from `TenantContext` (set from the token); services pass it into every query. Public endpoints derive the company from the slug or from the ticket token.
- **Visibility.** Staff reads and writes on one ticket first resolve whether the caller may see it; if not, the answer is 404. List and summary queries embed the rule in SQL.
- **Transactions.** A ticket change and its audit entry commit together. Emails are sent after the change. Automation runs after commit in its own transactions, so it can never roll back or block the change that triggered it.

## 4. Key flows

### 4.1 Create a ticket (staff)
`POST /tickets` → validate (type allowed, assignee/category/customer in this company, priority or impact+urgency, override reason) → check plan cap (if on) → number from the counter → compute SLA deadlines (policy for the priority, calendar if working hours) and snapshot hours → save → optional confidential marking in the same save → audit → notify assignee / shared inbox → publish automation event.

### 4.2 Anonymous submission
`POST /portal/{slug}/tickets` → rate limit → `PublicTicketIntake` forces HELPDESK, NORMAL, no assignee, no customer, not confidential → same creation path as above → returns reference and tracking token. Catalogue requests do the same after checking answers against the item's form.

### 4.3 Customer reply (portal or email)
Both entry points call the same service method. It looks up the ticket by token, applies the duplicate guard, then chooses: add only, resume from waiting, reopen, or create a follow-up (BUSINESS-RULES section 6). Email-in adds message-id de-duplication, auto-reply detection and quote stripping first.

### 4.4 SLA sweep
`DeskScheduler.checkDeskSlaBreach` runs at minute 0 of every hour (Africa/Johannesburg) and calls `DeskService.checkSlaBreaches()`: flag overdue resolution and first response, record misses in `desk_sla_events`, and evaluate warning rules (percent of time used) for open, unpaused tickets. Rules fire once per ticket and cycle thanks to the unique key on `desk_sla_events`. Only `DeskScheduler` triggers it (the billing scheduler's old call was moved out).

### 4.5 Automation
After commit, `DeskAutomationListener` receives an event (`TICKET_CREATED`, `CUSTOMER_REPLIED`, `STATUS_CHANGED`), `DeskAutomationService` loads active rules for the company in order, tests conditions (`DeskAutomationRules`), runs each action in its own transaction, and writes a row to `desk_automation_runs`. It skips confidential and closed tickets, and actions it takes do not publish further events.

## 5. Cross-cutting decisions and why

| Decision | Reason |
|---|---|
| Pure rule classes beside Spring services | They can be tested exhaustively and quickly, and read as the specification |
| `POST /tickets/{id}/action/{action}` instead of PATCH | Browsers block PATCH in cross-origin requests in this deployment |
| Counters, not `MAX + 1`, for numbers | Concurrency safety and no reuse |
| Policy hours snapshotted on the ticket | Editing a policy must not rewrite history |
| 404 for tickets a person may not see | Does not reveal that a confidential ticket exists |
| Platform support reaches Desk only through a facade | Prevents implied access to unrelated company data; every call is audited on the admin side |
| Rules never start other rules | No loops |
| Hard caps off by default and never block customers | A company at its limit must never lose a customer's request |
| Plain text everywhere (articles, comments, emails escaped) | Stored HTML injection was a real defect found in the audit |

## 6. Frontend structure (`handyflow-web/src/pages/desk/`)

| File | Role |
|---|---|
| `DeskPage.tsx` | The staff shell: sections by route (`/desk/:section?`), ticket list, ticket detail with tabs (conversation, details, files, access), new-ticket form, KPI strip (Tickets only); also `/desk/tickets/:ticketId` opens one ticket over the list |
| `DeskCataloguePanel`, `DeskApprovalsPanel`, `ApprovalDecision` | catalogue management and approvals |
| `KnowledgeBasePanel`, `KbSuggestions` | articles and the suggestions strip |
| `DeskRecordsPanel` | problems, changes, major incidents |
| `DeskReportsPanel` | reports, chart, table view, CSV |
| `DeskAutomationPanel` | rules and run log |
| `DeskCategoriesPanel`, `DeskTeamsPanel`, `DeskSettingsPanel`, `DeskUsagePanel` | setup screens |
| `TicketFiles`, `TicketAccess`, `UserPicker`, `downloadFile.ts` | ticket sub-views and helpers |
| `DeskPortal*Page`, `DeskPortalShell`, `PortalFiles`, `PortalKbSuggest`, `CatalogueRequestForm` | the public pages (no sign-in) |
| `desk.logic.ts`, `portal.logic.ts` | pure functions mirroring server rules (form checks, wording, ids) with unit tests |
| `deskUi.tsx`, `desk.css` | the small shared kit: buttons, fields, cards, empty states, confirm dialog, chips, tables, skeletons |

Navigation comes from `DESK_SECTIONS` in `src/navigation/moduleSections.ts` (groups Overview, Service, Setup; permissions per section). Routes live in `App.tsx`: `/desk/:section?`, `/desk/tickets/:ticketId`, and the public `/support/new/:tenantSlug`, `/support/catalogue/:tenantSlug`, `/support/kb/:tenantSlug`, `/support/kb/:tenantSlug/:articleId`, `/support/:token`.

The API client (`src/api/client.ts`) unwraps the `{success,message,data}` envelope once, so Desk code uses `response.data`. Server rules are mirrored in `*.logic.ts` so the screen can refuse early, but the server is always the authority.

## 7. Extending Desk

1. **New rule or setting:** put the rule in a pure class in `domain/model` with a test, call it from the service, add a migration for storage (new file, never edit an applied one), expose it in the controller with the right `@PreAuthorize`, audit it.
2. **Anything that lists tickets:** reuse the visibility rule (repository query or `DeskVisibilitySql`). Do not write a new list query that ignores it, and remember the two statements of the rule.
3. **Anything customer-facing:** go through the portal paths, add a rate limit pattern in `RateLimitFilter`, treat every input as hostile, return plain text only.
4. **Anything that reads a ticket by id:** go through the access check first so the answer is 404 for people who may not see it.
5. **Cross-module needs:** add a facade method; do not read another module's tables.
