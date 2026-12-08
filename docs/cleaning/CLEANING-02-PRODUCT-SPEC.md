# HandyFlow Cleaning: product specification (8 Dec 2026)

Status: planned. Merges both user blueprints, minus what other HandyFlow modules own (see `CLEANING-01` §3).

## 1. Product statement
**HandyFlow Cleaning is the operating system for cleaning contractors: from the first quote to the signed-off inspection and the monthly invoice.**
Tagline kept from doc 1: *Every Site. Every Shift. Every Standard.*

Five promises (doc 1 §18.2), each tied to a measurable feature:

| Promise | Proved by |
|---|---|
| Know where your people are assigned | Published roster per post, per site |
| Know whether the work was done | Task completion with configured evidence (proof of cleaning) |
| Know whether the standard was met | Weighted inspections with critical-fail rules |
| Know whether the contract makes money | Costing baseline vs actual, per site and contract |
| Know whether you are compliant | Wage-rule check on every costing; document and competency expiry |

## 2. Who it is for

| Segment | Size | Typical use | First tier |
|---|---|---|---|
| Domestic / residential | 2–20 staff | Once-off and recurring home cleans, Airbnb turnovers, move-in/out | Starter |
| Small office contractor | 10–60 | 3–15 sites, fixed monthly contracts, day staff | Growth |
| Government / tender contractor | 50–500 | Schools, clinics, municipal buildings; tenders; wage declarations | Business |
| Industrial / specialist | 20–300 | Factories, mines, high-pressure, rope access; heavy OHS | Business |
| National provider | 1,000–10,000+ | Hundreds of sites, regions, entities | Enterprise |

Competitive benchmark (operational maturity, not software rivals): Bidvest Prestige, Tsebo, Servest, Empact. Software rivals were not researched; do that before pricing (`CLEANING-05` §6).

## 3. Business models (tenant switches these on)
Capabilities, not products. A tenant can switch on several.

| Capability | Turns on |
|---|---|
| Contract cleaning | Contracts, posts, rosters, cleaning plans, inspections, SLA |
| Once-off and recurring jobs | Jobs, booking calendar, job quotes, customer sign-off |
| Specialist services (carpet, windows, floors, kitchen hygiene, disinfection) | Service-specific checklists, equipment requirements, competency checks |
| Industrial and high-risk | Method statements, risk assessments per task, working-at-heights and chemical competency gates |
| Hygiene and consumables | Dispenser and consumable replenishment rounds, consumption billing |
| Event and project | Temporary teams, project sites with end dates, post-event sign-off |

Rule: switching a capability off hides it and blocks new records; existing records stay readable (rule CFG-006).

## 4. Domains
16 domains in 5 groups. "Owns" means Cleaning stores it; "Uses" means another module stores it and Cleaning calls it.

### A. Commercial

| # | Domain | Owns | Uses | MVP (first sellable) | Later |
|---|---|---|---|---|---|
| A1 | Configuration and service catalogue | Business profile, capabilities, service offerings (link to Catalogue items), regions, branches, settings | Catalogue (sellable service items), billing (entitlements) | Setup wizard (light: checklist, as Agriculture A6), services, one branch | Regions, multi-entity |
| A2 | Clients and sites | Site tree: site → building → floor → zone → cleaning point; operating hours; access rules; site contacts | CRM/Customers (client record, contacts) | Sites and zones; QR code per zone | Parent client with many branch clients (40-branch client case) |
| A3 | Costing and quotations | Costing versions, cost lines, scenarios, approvals, snapshots | Wage rules (shared), Invoicing quotes (for job quotes) | Job quote (once-off) | Full contract costing engine (`CLEANING-05`) |
| A4 | Tender support | Cleaning costing attached to a tender; priced schedule; staffing plan; methodology text blocks | **Compliance & Tender** owns the tender, requirements, approvals, package | — | Push priced schedule and staffing plan into a Compliance & Tender package; tender win → contract handover |
| A5 | Contracts, SLA and mobilisation | Contract (scope, sites, posts, frequencies, consumable responsibility), versions, variations, SLA targets, mobilisation checklist, demobilisation, s197 transfer list | Invoicing billing plans (recurring billing), Documents | Simple contract: client, sites, posts, monthly fee | SLA engine, mobilisation score, variations, renewals, demobilisation |

### B. Workforce

| # | Domain | Owns | Uses | MVP | Later |
|---|---|---|---|---|---|
| B1 | Cleaning workforce profile | Skills, specialisations, site authorisations, uniform and PPE issue, relief-pool flag, field login link | **HR** (employee master, contract, leave, documents), Training (certificates), Recruiter | Profile on top of HR employee; site authorisation | Competency gates, PPE register, relief pool |
| B2 | Posts, rosters and relief | Posts per site, shift templates, rosters, assignments, swaps, relief requests | Shared field-workforce engine (decision C2), HR leave (availability) | Weekly roster per site, publish, conflict check | Rotations, relief recommendation, coverage forecasting |
| B3 | Attendance and timesheets | Clock events, verification method, corrections, timesheets, approvals | HR payroll (approved hours in), shared field-worker auth | Supervisor-led register + phone clock-in; timesheet approval; hours to HR | Kiosk, QR, geofence policy, biometric via provider, offline |

### C. Service delivery

| # | Domain | Owns | Uses | MVP | Later |
|---|---|---|---|---|---|
| C1 | Cleaning plans and tasks | Task templates, plans per zone, frequency rules, generated tasks, completions, evidence requirements | Evidence (photos), Notifications | Plans, daily task list, mobile checklist, photo on critical tasks | SOP library, timed tasks (e.g. every 2 h), QR-scan-to-complete |
| C2 | Jobs | Once-off and recurring jobs, booking calendar, team and equipment, customer sign-off, job costs | Invoicing (invoice), CRM | Job → schedule → complete → sign-off → invoice | Public booking page (decision C10), route planning |
| C3 | Quality, complaints and corrective actions | Inspection templates (versioned), inspections, scores, critical items, complaints, corrective actions, reinspection | Evidence | Inspection with weighted score and critical fail; complaints with owner and due time | Client-run inspections, trend and root-cause, SLA timers |
| C4 | Site command and handover | Live site view, exceptions, shift handover notes | — | Site day view (present/absent, tasks done/open) | Handover workflow with acknowledgement, national command view |

### D. Resources and safety

| # | Domain | Owns | Uses | MVP | Later |
|---|---|---|---|---|---|
| D1 | Consumables and chemicals | Site stock locations, issues, consumption per site, chemical register (SDS reference, dilution, PPE, hazards), replenishment rounds | Catalogue (products), Supply Chain / AP (buying), Documents (SDS file) | — | Issue to site, consumption vs budget, SDS-expiry block |
| D2 | Equipment | Cleaning machine register, allocation to site, service due, downtime | Fleet (vehicles stay in Fleet) | — | Service schedule, downtime → contracts affected |
| D3 | Health and safety | Site risk assessment, method statements, incidents, near misses, PPE checks, safety file pack | Documents, Training | Incident report from the field | Risk assessments, safety file PDF, competency gates for high-risk tasks |

### E. Finance and insight

| # | Domain | Owns | Uses | MVP | Later |
|---|---|---|---|---|---|
| E1 | Billing feed and profitability | Billable events (job complete, consumables, approved extra work), cost allocation per site, profitability read model | **Invoicing** billing plans, Accounting (via Invoicing), HR (labour cost) | Job → invoice; contract monthly fee → recurring invoice | Contract profitability vs costing baseline; service credits |
| E2 | Client portal | Portal views and permissions per client contact and site | FM portal pattern (`PORTAL_USER`) | — | Sites, schedules, inspection results, complaints, invoices, approvals |
| E3 | Reports and KPIs | Metric catalogue, read models, report exports | Shared reporting, PDF renderer | Site day report, attendance register, monthly client report PDF | Executive, tender, workforce, consumption, safety reports |

Not a Cleaning domain (owned elsewhere): recruitment, payroll, accounting ledger, tender lifecycle, training delivery, purchasing, vehicles, document storage. **Subcontractors** come late (CL-R9): vendor record, compliance documents, limited portal access to allocated jobs.

## 5. Roles (shipped as templates)

| Template | Typical person | Sees | Can do |
|---|---|---|---|
| Cleaning Owner / Admin | Owner, MD | Everything in the tenant | Configure, approve anything (maker-checker still applies where set) |
| Operations Manager | Ops manager | All sites in scope | Rosters, publish, relief, task plans, inspections |
| Contract Manager | Account manager | Assigned contracts and their sites | Contracts, variations, SLA, client reports; margins if granted |
| Site Supervisor | Supervisor, team leader | Own sites only | Attendance register, corrections (with reason), task verification, inspections, incidents, handover |
| Cleaner (field) | Cleaner | Own shifts and tasks only | Clock in/out, complete tasks, report incidents |
| Quality Inspector | Inspector | Sites in scope | Inspections, corrective actions |
| Costing Analyst | Estimator, tender analyst | Costings | Create costings; cannot approve own |
| Finance Approver | Finance manager | Costings, margins, billing | Approve costings and service credits |
| Client portal user | Client facilities manager | Own client's authorised sites | View, raise complaints and requests, approve extra work |
| Subcontractor user (later) | Vendor | Allocated jobs only | Update job, upload evidence |

Salary and bank data are never in Cleaning; anyone needing pay data uses HR permissions.

## 6. Main user journeys (acceptance stories)
1. **Domestic firm (Starter):** owner adds a customer, books a recurring Friday clean, assigns two cleaners, cleaners see it on the phone, tick the checklist with two photos, customer signs on the phone, invoice goes out from Invoicing.
2. **Office contractor (Growth):** creates a client with 3 sites, zones and posts; publishes next week's roster; supervisor marks attendance on site for staff without phones; one cleaner is absent and the supervisor picks a relief cleaner who is authorised for that site; Friday the supervisor approves the timesheet; month-end hours flow to HR payroll and the monthly fee to Invoicing.
3. **Quality (Growth):** inspector scores Floor 2 at 91% but the kitchen fails a critical item; the inspection fails; a corrective action is assigned with a due time; reinspection passes; the client sees both in the portal.
4. **Tender (Business):** estimator builds a costing for 12 schools in Area A: posts, hours, wage rule 2026-03, cover factor, bonus, consumables; margin is below target so finance approves with a reason; the priced schedule and staffing plan go into the Compliance & Tender package; the bid is won; one click creates the draft contract, sites, posts and baseline.
5. **Mobilisation (Business):** contract shows readiness 85%: equipment 60%; activation is blocked until equipment reaches 100% or a director records an exception.
6. **Profitability (Business):** contract manager sees month 3 labour 9% above baseline because of overtime at two sites.
7. **Exit (Business):** contract not renewed; demobilisation checklist; staff list marked for s197 transfer to the incoming contractor or redeployment; final client report.

The end-to-end acceptance test from doc 2 §21.1 remains the bar for calling the module complete.

## 7. Screens

**Web navigation** (shown by capability and permission, never all at once for a small tenant):
- Overview: Today, My work, Executive (Business+)
- Commercial: Clients & sites, Quotes & costing, Contracts, Tenders (link into Compliance & Tender)
- People: Cleaning staff, Rosters, Attendance, Relief
- Operations: Cleaning plans, Daily tasks, Jobs, Inspections, Complaints, Corrective actions, Handover
- Resources: Consumables, Chemicals, Equipment
- Safety: Incidents, Risk assessments, Safety files
- Finance: Billing, Profitability
- Admin: Setup, Services, Branches & regions, Roles, Approval rules, Audit log

**Field app:** Home, My shift, My tasks, Clock in/out, Incidents, Messages, Profile. Supervisor adds: Register, Inspections, Relief, Handover. Large buttons, icons with text, works on a cheap Android phone and on a shared site device.

## 8. KPI catalogue (one definition each, in code)

| KPI | Formula | Notes |
|---|---|---|
| Attendance rate | Present rostered shifts ÷ rostered shifts | Cancelled shifts excluded; relief cover counts as present for the post, not for the absent person |
| Post coverage | Posts filled ÷ posts required, per shift | The figure clients care about |
| Task completion | Completed due tasks ÷ due tasks | Rescheduled tasks judged on their new due time; cancelled excluded |
| Quality score | Weighted points achieved ÷ applicable weighted points | Any critical fail = FAILED regardless of score |
| SLA compliance | Obligations met ÷ obligations measured | Paused periods need a reason |
| Absenteeism | Unplanned absence hours ÷ rostered hours | Approved leave excluded |
| Gross margin | (Revenue − direct cost) ÷ revenue | Never markup |
| Labour cost ratio | Direct labour ÷ revenue | |
| Consumables variance | Actual − budgeted consumable cost | Per site per month |
| Tender win rate | Awarded ÷ decided | From Compliance & Tender data |

Each KPI also records: sources, inclusions, period, time zone (SAST), owner, version.
