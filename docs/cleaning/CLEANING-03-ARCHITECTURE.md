# HandyFlow Cleaning: architecture (8 Dec 2026)

Status: planned. Follows the existing platform (Spring Boot 3.4.5, Java 21, Spring Modulith, Postgres 16, Flyway; React 19 + Vite + TypeScript). Repo conventions are taken from the audits and `facilitiesmanagement`; confirm each in the code audit (CL-0, step 1) before building.

## 1. Placement

**One Spring Modulith application module: `za.co.handyflow.platform.cleaning`**, module key `cleaning`, web pages under `handyflow-web/src/pages/cleaning/`.

Why a separate module and not an extension of Facilities Management (FM): FM is planned maintenance of building assets (PPM, work orders, technicians). Cleaning is labour deployment against posts and zones, with wage-rule costing. They share the client-portal and billing patterns, not the data. The platform's own convention is one module per industry vertical with no dependency between siblings (see `facilitiesmanagement/package-info.java`). Risk: a tenant running both has two site registers. Recorded as decision C1.

### Allowed dependencies (target)
```
@ApplicationModule(allowedDependencies = {
  "shared", "identity", "billing",        // tenant, FeatureGuard, entitlements
  "hr",                                     // HrFacade: employees, leave, submit approved hours
  "crm",                                    // customers and contacts (confirm module name)
  "catalogue",                              // service and product items
  "invoicing",                              // quotes, invoices, billing plans
  "compliancetender",                       // facade: attach priced schedule to a tender
  "evidence", "notifications", "documents",
  "fieldworkforce"                          // shared engine, if decision C2 = yes
})
```
Rules (from the Module Combinations audit):
- Cleaning calls other modules; they never call Cleaning. HR does not listen to Cleaning events; Cleaning calls `HrFacade` to hand over approved hours.
- Every call to a paid module goes through `Modules.isOn(tenant, "x")` and declares **skip, fall back or offer**:

| Seam | Module off → behaviour |
|---|---|
| HR | Fall back: Cleaning keeps a minimal worker record (name, phone, employee number); timesheets export to CSV instead of HR payroll |
| Invoicing | Required for billing (free with any paid module, decision M1) |
| Compliance & Tender | Skip: costing still works; "Attach to tender" hidden |
| Training | Fall back: certificates recorded as documents on the cleaning profile |
| Supply Chain / AP | Skip: stock issues recorded without purchase links |
| Accounting | Never called directly; Invoicing handles posting |

## 2. Shared field-workforce engine (decision C2)
Cleaning and Security (guarding) solve the same core problem: deploy hourly staff to posts at client sites, prove they were there, pay them under a sectoral wage rule, show the client.

| Concern | Today in Security | Proposed shared engine `fieldworkforce` |
|---|---|---|
| Worker login without email | Guard JWT, phone + PIN, device lock | `FieldWorkerJwtFilter` that sets and clears `TenantContext` (fixes Security P0-1), integration-tested |
| Posts and shifts | Security shifts, rotations | `Post`, `ShiftTemplate`, `Shift`, `ShiftAssignment` keyed by `(module, siteRef)` |
| Clock-in | Device sessions, geofence, client-asserted flags (fixed in Nov) | `ClockEvent` with server-side verification and method (PHONE, SUPERVISOR, KIOSK, QR, BIOMETRIC_PROVIDER) |
| Relief | Shift swaps | Swap and relief requests with approval |
| Timesheets | Security payroll periods | `Timesheet` → approved hours → HR |

Plan: Cleaning is built on the engine from day one. Security moves onto it in its own later project. If decision C2 is "no", Cleaning builds these inside `cleaning.workforce` with the same shapes so a later merge is mechanical.

## 3. Internal package layout
```
platform.cleaning
├── config            business profile, capabilities, services, branches, regions, settings
├── commercial
│   ├── site          site tree, zones, cleaning points, QR codes
│   ├── costing       costing, versions, lines, scenarios, approval, snapshot
│   ├── contract      contract, versions, posts, SLA targets, variations, mobilisation, demobilisation
│   └── tender        adapter to compliancetender only (no tender tables)
├── workforce         cleaning profile, site authorisation, PPE/uniform, relief pool
│                     (rosters/attendance in fieldworkforce, or here if C2 = no)
├── delivery
│   ├── plan          task templates, cleaning plans, task generation
│   ├── task          tasks, completions, evidence requirements
│   ├── job           once-off and recurring jobs, sign-off
│   ├── quality       inspection templates, inspections, corrective actions
│   ├── complaint     complaints
│   └── handover      shift handover
├── resources         site stock, consumption, chemicals, equipment
├── safety            risk assessments, incidents, PPE checks, safety file
├── finance           billable events, cost allocation, profitability read model
├── portal            client portal data controllers
├── reporting         metric catalogue, read models, PDF reports
├── rules             adapter to shared wage-rule table
└── api / dto / application / domain   (per existing module convention)
```
Expose only named interfaces (`CleaningFacade` for portal/reporting reads). No JPA entities in DTOs or across modules.

## 4. Data model

Conventions (from FM and provider modules): `@Id UUID id = UUID.randomUUID()`, `tenant_id` on every row, boxed `@Version Long version`, `created_at/updated_at/created_by/updated_by`. **Differences from older modules, on purpose:** statuses are Java enums stored as text **with a DB check constraint** (CT B1 lesson); unique constraints include `tenant_id`; no cascading deletes on contracts, costings, attendance or inspections; soft delete with `deleted_at` where the UI allows delete.

Table prefix `cln_` (confirm no clash). MVP tables first, later tables marked (L).

| Area | Tables |
|---|---|
| Config | `cln_business_profile`, `cln_capability`, `cln_service_offering` (→ catalogue item), `cln_branch`, `cln_region` (L), `cln_setting` |
| Sites | `cln_site` (→ crm customer, branch, timezone, geo point, geofence radius), `cln_site_building`, `cln_site_floor`, `cln_zone`, `cln_cleaning_point` (L), `cln_site_contact`, `cln_site_access_rule` |
| Contracts | `cln_contract`, `cln_contract_version`, `cln_contract_site`, `cln_post` (site, zone, role, hours, days), `cln_sla_target` (L), `cln_contract_variation` (L), `cln_mobilisation_item` (L), `cln_transfer_list` (L, s197) |
| Costing | `cln_costing`, `cln_costing_version` (immutable once approved), `cln_cost_line`, `cln_costing_scenario` (L), `cln_costing_approval`, `cln_costing_snapshot` (JSONB of every input and rule version) |
| Workforce | `cln_worker_profile` (→ hr employee id, or own minimal record when HR off), `cln_worker_skill`, `cln_site_authorisation`, `cln_ppe_issue` (L) |
| Field workforce (shared or `cln_`) | `fw_shift_template`, `fw_roster`, `fw_shift`, `fw_shift_assignment`, `fw_swap_request`, `fw_relief_request`, `fw_clock_event`, `fw_clock_correction`, `fw_timesheet`, `fw_timesheet_line`, `fw_device` |
| Delivery | `cln_task_template`, `cln_plan`, `cln_plan_version`, `cln_plan_item` (zone, template, frequency rule), `cln_task` (unique `(tenant, plan_item, due_at)` so generation is idempotent), `cln_task_completion`, `cln_job`, `cln_job_assignment`, `cln_job_signoff` |
| Quality | `cln_inspection_template`, `cln_inspection_template_version`, `cln_inspection_item_def`, `cln_inspection`, `cln_inspection_result`, `cln_corrective_action`, `cln_complaint` |
| Resources | `cln_stock_location` (L), `cln_stock_movement` (L), `cln_chemical` (L), `cln_equipment` (L), `cln_equipment_service` (L) |
| Safety | `cln_incident`, `cln_risk_assessment` (L), `cln_method_statement` (L) |
| Finance | `cln_billable_event`, `cln_cost_allocation` (L), `cln_profitability_month` (read model, L) |
| Rules (shared, decision C6) | `wage_rule_instrument`, `wage_rule_version`, `wage_rate` (area, category, effective dates), `wage_area_mapping` (municipality → area), `wage_rule_approval` |
| Audit | Existing platform audit; field-level history on contract, costing, timesheet, inspection |

Photos and files are references to Evidence and Documents rows, never bytes in Cleaning tables.

Volume notes: tasks and clock events are the big tables (national tenant: ~5,000 staff × 2 events/day; ~50k tasks/day). Index `(tenant_id, site_id, due_at)` and `(tenant_id, worker_id, occurred_at)`. Partition only when measured.

## 5. Events (transactional outbox, at-least-once, idempotent consumers)

| Event | Raised when | Consumed by (inside Cleaning unless noted) |
|---|---|---|
| `CleaningContractActivated` | Contract goes ACTIVE | Task generation, billing plan creation (Invoicing facade call, not listener) |
| `CleaningRosterPublished` | Roster published | Notifications |
| `CleaningShiftUncovered` | Post has no one at shift start − N min | Relief, supervisor alert |
| `CleaningTimesheetApproved` | Timesheet approved | Cleaning calls `HrFacade.submitApprovedHours` (HR does not listen) |
| `CleaningTaskCompleted` | Task completed | Quality sampling, site view |
| `CleaningInspectionFailed` | Inspection FAILED | Corrective action, contract manager alert |
| `CleaningComplaintOverdue` | SLA timer passes | Escalation |
| `CleaningCostingApproved` | Costing approved | Snapshot frozen; Compliance & Tender attach |
| `CleaningTenderAwarded` | Compliance & Tender marks awarded (Cleaning polls or is called via facade) | Contract handover |
| `CleaningChemicalSdsExpired` | Daily sweep | Block issue, alert |

Schedulers (task generation, uncovered-shift check, SLA timers, expiry sweeps) each hold a scheduler lease and use the SAST clock bean.

## 6. API

Base path `/api/v1/cleaning`. Use the existing `ApiResponse` wrapper, `@PreAuthorize`, `featureGuard.requireModule("cleaning")` and `featureGuard.requireFeature("cleaning.<feature>")` on every controller. Paging on every list; no `size=200` lists.

| Group | Main endpoints |
|---|---|
| Config | `GET/PUT /config`, `GET/POST /services`, `GET/POST /branches` |
| Sites | `GET/POST /sites`, `GET/PATCH /sites/{id}`, `POST /sites/{id}/zones`, `GET /sites/{id}/qr-codes.pdf`, `POST /sites/{id}/close` |
| Contracts | `GET/POST /contracts`, `PATCH /contracts/{id}` (draft only), `POST /contracts/{id}/activate`, `/posts`, `/variations`, `/mobilisation`, `/demobilise`, `GET /contracts/{id}/performance` |
| Costing | `POST /costings`, `POST /costings/{id}/calculate`, `/scenarios`, `/submit`, `/approve`, `/reject`, `/clone`, `GET /costings/{id}/snapshot`, `POST /costings/{id}/attach-to-tender` |
| Workforce | `GET /workers`, `GET/PATCH /workers/{id}/profile`, `/site-authorisations`, `GET /relief-pool` |
| Rosters (or `/api/v1/fieldworkforce`) | `GET/POST /rosters`, `/assignments`, `POST /rosters/{id}/validate`, `/publish`, `GET /coverage`, `GET /relief-candidates?shiftId=` |
| Attendance | `POST /attendance/register` (supervisor bulk), `GET /attendance`, `POST /attendance/{id}/corrections`, `GET /timesheets`, `POST /timesheets/{id}/approve`, `POST /timesheets/{id}/send-to-payroll` |
| Delivery | `GET/POST /plans`, `GET /tasks`, `POST /tasks/{id}/verify`, `GET/POST /jobs`, `/schedule`, `/assign`, `/complete`, `/sign-off`, `/invoice` |
| Quality | `GET/POST /inspection-templates`, `POST /inspections`, `/complete`, `GET/POST /complaints`, `/assign`, `/resolve`, `GET/POST /corrective-actions`, `/close` |
| Reports | `GET /reports/site-day`, `/attendance-register`, `/client-monthly.pdf`, `/profitability` |
| Portal | `/api/v1/cleaning/portal/me/sites`, `/inspections`, `/complaints`, `/invoices` (`PORTAL_USER`, own client only, no FeatureGuard per FM convention) |
| Field | `/api/v1/cleaning/field/me/shifts`, `/clock-in`, `/clock-out`, `/tasks`, `/tasks/{id}/complete`, `/incidents`, `POST /sync` (batch, idempotent) |

Every POST that creates money, attendance or a completion takes an `Idempotency-Key`. Optimistic locking via `version` in the request body or `If-Match`. Error codes `CLEANING_<AREA>_<REASON>`, e.g. `CLEANING_ROSTER_EMPLOYEE_ON_LEAVE`.

## 7. Field app and offline

**Recommendation (decision C7): a PWA first**, built from the React codebase, installable on Android, with an IndexedDB outbox. Reason: no native HandyFlow app exists, PWAs work on cheap Android phones and shared devices, and one codebase. Known limit: iOS background sync is weak, so iOS users sync when the app is open. Go native only if pilots show the PWA failing.

| Topic | Design |
|---|---|
| Login | Phone + PIN for workers (no email), device registration, short-lived token with refresh, revoke on termination or suspension immediately (Security lesson) |
| Who can use it | Cleaner, supervisor, inspector modes from one app, by role |
| Without a phone | Supervisor register (mark present/late/absent for the shift) and a shared site device in kiosk mode with PIN per worker |
| Data on device | Only own shifts, own tasks, site zones and templates for today and tomorrow; no salary, ID or bank data ever cached |
| Offline outbox | Each action has a client UUID, device id, captured-at time and payload version; server stores both captured-at and received-at |
| Sync | `POST /field/sync` batch; server re-checks identity, permission and rules; each item returns ACCEPTED, DUPLICATE, REJECTED (reason) or CONFLICT |
| Conflicts | Duplicate clock-in → DUPLICATE; task already completed → DUPLICATE; task reassigned while offline → CONFLICT for supervisor; worker deactivated → REJECTED; site closed → REJECTED; template changed → keep the version captured |
| Photos | Compressed on device, uploaded to Evidence separately with retry; completion accepted before the photo arrives, flagged "evidence pending" |
| Location | Read only at clock-in/out and evidence capture, never tracked continuously; policy per site (off, record only, required) |
| Data use | Low-data mode: thumbnails only, no auto refresh on mobile data |
| Language | All strings from day one in a resource file; translations later |

## 8. Security and access

Five scopes, as doc 2 §13.1: tenant → entity (L) → region/branch → site/contract → field. Implemented as one `CleaningAccess` service that every query uses (pattern: HR `HrAccess`, `PayrollAccess`).

### Permissions
| Permission | Use |
|---|---|
| `CLEANING_READ` / `CLEANING_MANAGE` / `CLEANING_ADMIN` | Platform triplet (auto-granted to ADMIN by `createModule()`) |
| `CLEANING_CONFIG_MANAGE` | Setup, services, rules settings |
| `CLEANING_ROSTER_PUBLISH` | Publish rosters |
| `CLEANING_ATTENDANCE_ADJUST` | Correct clock records (reason required) |
| `CLEANING_TIMESHEET_APPROVE` | Approve timesheets (not own corrections) |
| `CLEANING_COSTING_APPROVE` | Approve costings (not own) |
| `CLEANING_MARGIN_READ` | See costs, margins, profitability |
| `CLEANING_CONTRACT_APPROVE` | Activate contracts, approve variations |
| `CLEANING_INSPECTION_APPROVE` | Sign off inspections, close critical actions |
| `CLEANING_SAFETY_MANAGE` | Incidents, risk assessments, SDS |
| `CLEANING_SCOPE_ALL_SITES` | See all sites (otherwise only assigned sites) |
| `CLEANING_FIELD` | Field app (worker token) |
| `PORTAL_USER` | Client portal (existing) |

Separation of duties: costing (maker analyst, checker finance), timesheet correction (supervisor, approver), contract variation, stock adjustment, safety closure. Sole-approver exception only when the tenant policy allows it and only with a logged reason; switching approvals off needs a second admin (CT S5 lesson).

### Data protection (POPIA)
- Personal data stays in HR; Cleaning shows names and masked IDs only.
- Location data: purpose shown to the worker at first clock-in; kept 13 months then aggregated (decision C15).
- Biometric data: never stored by HandyFlow; provider returns a match result only (decision C16).
- Photos: guidance to avoid people; retention per tenant setting, default 24 months.

## 9. Non-functional targets (to test, not promise)
API p95 < 500 ms; site-day view p95 < 2 s for a 300-site tenant; sync of 500 queued actions < 30 s; task generation for 50k tasks/day under 10 min off-peak. Load scenarios: 50 staff/5 sites; 500/100; 2,500/300; 10,000/1,000.
