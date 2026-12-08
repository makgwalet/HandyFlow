# HandyFlow Cleaning: roadmap, tests and risks (8 Dec 2026)

Status: planned, not scheduled. Work is delivered as numbered chunks (CL-01, CL-02 …) of a few files each with notes, per the usual way of working (`HANDOVER-2026-12-06.md`).

## 1. Order in one line
**Prerequisites in other modules → code audit → foundation → run a site → field app and payroll hand-off → quality and portal → jobs → costing and tenders → contracts and billing → relief and handover → resources and safety → enterprise.**

Changed from the blueprints: operations come before tenders, because that is what makes the product usable and sellable at Starter and Growth.

## 2. CL-0: prerequisites (not Cleaning code)

| # | Prerequisite | Owner module | Why Cleaning needs it | Source |
|---|---|---|---|---|
| P1 | Code audit of reusable parts: HR facade, CRM customers, Catalogue items, Invoicing quotes and billing plans, Evidence, Documents, Notifications, FM portal auth, Security shifts and guard auth, Compliance & Tender facade, tier book, `Modules.isOn` | All | Confirms every assumption in `CLEANING-03`; produces `MODULE-AUDIT-cleaning-reuse.md` | Doc 2 "next step"; this pack |
| P2 | Weekly, fortnightly and hourly pay; pay groups; Sunday/PH/overtime earnings | HR | Cleaners are mostly hourly and often weekly-paid; HR pays monthly only today | HR audit 2.1, 3.5 |
| P3 | HR permission fixes and role templates | HR | Cleaning reads HR employee data; `USER_*` leaks must be closed first | HR audit 2.4 |
| P4 | Compliance & Tender integrity and buyer-pricing fixes (CT-01, CT-02, CT-03) | Compliance & Tender | Cleaning attaches priced schedules to tenders | CT audit B1–B4, S1 |
| P5 | `Modules.isOn` wrapper and `useModule` hook (seam fix step 1) | billing / platform | Every Cleaning seam uses it | Combinations audit |
| P6 | Contract billing phase 1 (billing plans and period runs in Invoicing) | Invoicing | Recurring contract billing (needed by CL-R6, not before) | Contract Billing Plan |
| P7 | Field-worker auth that sets tenant context, with integration test | Security / shared | Cleaning's field app must not repeat Security P0-1 | Security re-audit P0-1 |
| P8 | Shared wage-rule table with two-person approval and 2026/27 contract-cleaning rows confirmed from the Gazette | Platform / HR | Costing and hour classification | `CLEANING-05` §1.1 |
| P9 | Branded client mail (`BrandedMailer`) | Shared | Client reports and portal invites | Security re-audit |

P2, P3, P5, P7 are needed before CL-R1. P4, P8 before CL-R5. P6 before CL-R6.

## 3. Releases

| Release | Scope | Gate (must be shown working) | Tier it unlocks |
|---|---|---|---|
| **CL-R0 Foundation** | Module skeleton, catalogue row, entitlements, permissions and role templates, `CleaningAccess` scoping, setup checklist, services, branches, audit, SAST clock, PDF and mail plumbing | Two tenants cannot see each other; supervisor cannot see an unassigned site; Modulith verify passes | — |
| **CL-R1 Run a site** | Clients (CRM) and sites with buildings/floors/zones and QR; cleaning plans and task generation; worker profile on HR employee; posts and weekly roster with conflict and leave checks; publish; supervisor attendance register; web daily task list; site day view | A 3-site tenant runs one week: roster published, attendance recorded for staff without phones, tasks generated once and ticked | — |
| **CL-R2 Field app and payroll** | PWA: login by phone + PIN, my shift, clock-in/out with site policy, task checklist, photos via Evidence, incident report, offline outbox and sync; shared device mode; timesheets with corrections and approval; hours to HR payroll | Clock-in offline, sync twice, one record; terminated worker locked out at once; approved hours appear in an HR pay run with links back | **Starter** (with R4) |
| **CL-R3 Quality and portal** | Inspection templates (versioned), weighted scoring, critical fail, corrective actions, reinspection; complaints with SLA timers; client portal (sites, schedules, inspections, complaints); monthly client report PDF | Critical fail with 95% score shows FAILED; portal user sees only own sites | **Growth** (with R6) |
| **CL-R4 Jobs** | Once-off and recurring jobs, booking calendar, rate cards, job quotes via Invoicing, team assignment, customer sign-off, job invoice, job cost | Domestic journey (`CLEANING-02` §6.1) end to end | Starter |
| **CL-R5 Costing and tenders** | Costing engine, posts × cover factor, wage rule by site area and month, provisions, scenarios, approval matrix, snapshot, buyer priced schedule, attach to Compliance & Tender | Worked example in `CLEANING-05` §1.3 reproduced to the rand; rule change does not move the old costing; buyer PDF shows no cost or profit | Business |
| **CL-R6 Contracts and billing** | Contracts with versions, posts and scope; tender award → draft contract; mobilisation checklist and score; recurring billing plan; variations; SLA engine; profitability vs baseline; renewals; demobilisation and s197 staff list | Doc 2 §21.1 scenario up to "bills the client and calculates actual profitability" | Growth (contracts, billing), Business (SLA, mobilisation, profitability) |
| **CL-R7 Relief and command** | Uncovered-shift alerts, relief recommendation (skills, authorisation, hours, rest, distance if permitted), swaps, rotations, shift handover, operations dashboard | Three absences → three valid ranked candidates, none breaking a rule | Growth |
| **CL-R8 Resources and safety** | Site stock and consumption vs budget, chemicals with SDS block, equipment register and servicing, risk assessments, method statements, safety file PDF, competency gates | Expired SDS blocks issue; high-risk task blocked without risk assessment | Business (Growth: consumables) |
| **CL-R9 Enterprise** | Regions and region-scoped managers, multi-entity (after HR has entities), subcontractors and their portal, API and webhooks, executive and national dashboards, AI assistant (read-only, explained), load-tested at 10,000 workers | Load scenarios pass targets; region manager sees only own region | Enterprise |

Each release also meets the definition of done in doc 2 §17.3 (requirements, model, API, permissions, validation, UI, migration, audit, tests, docs, tenant isolation, entitlement checks).

## 4. Test plan

| Kind | What it proves | From |
|---|---|---|
| Unit (rules) | Every rule ID in `CLEANING-04` has a named test | This pack |
| Golden costing tests | Fixed inputs → fixed totals to the cent; old snapshots re-run unchanged | CST-013 |
| Testcontainers integration | Tenant isolation, site scoping, field login → clock-in → timesheet → HR, tender award → contract | Lessons from Security and HR |
| Permission matrix | Each endpoint × each role template → expected 200/403; fails if a new endpoint has no rule | HR audit §4 |
| Modulith | Allowed dependencies only; no Cleaning listener in HR | Combinations audit |
| Seam on/off | Each seam with the other module off behaves as declared | Combinations audit |
| Offline sync | Duplicates, conflicts, reassigned tasks, deactivated worker, clock skew | ATT-003/004 |
| Time zone | Shifts crossing midnight SAST; month boundaries; 00:00–02:00 SAST cases | Security and HR lessons |
| Load | 4 scenarios in `CLEANING-03` §9 | Doc 2 §15.2 |
| UI | Each journey in `CLEANING-02` §6 | Doc 1 §14.1 |

Key scenarios kept from doc 1 §14.1 (all 14) plus: relief cannot be offered to someone on leave; a shift covered by relief counts toward post coverage but not the absent worker's attendance; portal link to an inspection photo fails for another client; a costing below floor cannot be approved even by an admin.

## 5. Risk register

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | Scope too large; module never ships | High | High | Release gates; Starter sellable after R2 + R4 |
| R2 | Duplicates Security/FM/HR features, doubling bugs | High | High | Reuse map; shared field-workforce engine (C2); code audit P1 |
| R3 | HR cannot pay hourly/weekly staff | Certain today | High | Prerequisite P2; until then, export timesheets to CSV |
| R4 | Wrong wage rule loaded → illegal underpricing or wrong pay | Medium | High | Two-person approval, source document, impact report, adviser sign-off |
| R5 | Field app unusable on cheap phones, no data, low literacy | Medium | High | PWA, supervisor register, kiosk mode, icons, languages, pilot with 2 firms |
| R6 | POPIA breach via location, photos or biometrics | Medium | High | Location only at events, retention limits, no biometrics stored, photo guidance |
| R7 | Offline sync creates duplicate attendance or pay | Medium | High | Idempotency keys, unique constraints, ATT-013 |
| R8 | Cross-tenant or cross-site leak | Low | High | `CleaningAccess` in every query; permission matrix and isolation tests |
| R9 | Pricing wrong for the market | Medium | Medium | Competitor research and customer tests before launch |
| R10 | Compliance & Tender bugs undermine tender integration | High today | Medium | Prerequisite P4 |
| R11 | Mobilisation or relief logic too rigid for real sites | Medium | Medium | Exceptions with reason and approval everywhere a block exists, except legal floors |
| R12 | Performance at national scale (tasks, clock events) | Low early | Medium | Indexes from day one; read models for dashboards; partition when measured |
| R13 | Tenant running FM and Cleaning has two site registers | Medium | Low | Decision C1; later shared client-site reference |
| R14 | Regulatory change mid-contract | Certain yearly | Medium | Escalation clauses in costing; impact report per contract on rule publish |

## 6. Document set still to write at build time
Doc 2 §21 asks for 18 documents. This pack covers vision, requirements, rules, pricing, architecture, data, API, security, compliance, roadmap, tests and risks in compressed form. Still to write when work is scheduled: UI/UX screen specs per release, integration contracts per seam (after P1), mobile sync protocol detail, operations runbook, OpenAPI generated from code.
