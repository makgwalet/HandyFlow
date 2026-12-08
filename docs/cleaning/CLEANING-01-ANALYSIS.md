# HandyFlow Cleaning: review of the two blueprints (8 Dec 2026)

## 1. Verdict

| Question | Answer |
|---|---|
| Is the direction right? | **Yes.** Configurable business models, versioned wage rules, tender-to-contract handover, proof of cleaning, site-scoped access, offline field work and AI that only advises are all sound choices. |
| Can it be built as written? | **No.** It is too big (18–22 domains), and it was written without knowing the codebase. Roughly half of it already exists in other HandyFlow modules. Built as written, HandyFlow would end up with a third site register, a third roster, a third payroll path and a second tender system. |
| What should change? | Cleaning owns the cleaning-specific domain: site zones, cleaning plans, task evidence, inspections, contract costing, consumption, mobilisation. It reuses HR, CRM, Compliance & Tender, Invoicing (billing plans), Evidence, Notifications and Documents, and shares a field-workforce engine with Security. |
| Biggest strength | It treats cost and compliance as one problem. Price a contract below the legal labour floor and you lose either the money or the labour case. The engine is designed to block that. |
| Biggest weakness | It starts with tenders. Both release plans put tender and costing first and staff, rosters and attendance second, so nobody can run a site until phase 2. The Starter tier, which has no tenders, would have nothing to sell. |

## 2. What the blueprints get right (keep)
- Business models as **capabilities a tenant switches on**, not separate products (doc 1 §3).
- **Effective-dated, versioned regulatory rules** that never rewrite history, plus a costing snapshot that records the rule version used (doc 2 §4.3).
- **Margin vs markup** spelled out, with worked numbers (doc 2 §5.6). Checked: R265,000 ÷ 0.8 = R331,250 (20% margin); a 20% markup gives R318,000 = 16.67% margin; doc 1's R55,000 ÷ R320,000 = 17.19%. All correct.
- **Critical failures cannot be averaged away** in inspections (QUA-003), and a mandatory tender failure cannot be outscored (doc 2 §11.2).
- **Mobilisation readiness** as its own workflow (doc 2 §10.2). Winning a contract is not the same as being ready to start it.
- **No last-write-wins** for attendance, money or approvals in offline sync (doc 2 §9.2).
- **Downgrades never delete data** (doc 2 §5.5).
- **AI advises, never approves** (doc 1 §7.3).
- **Separate employee records from logins** (doc 1 §17). Most cleaners will not be app users.
- **The final acceptance scenario** (doc 2 §21.1) is a good definition of "finished".

## 3. Overlap with what HandyFlow already has
The blueprints assume a blank slate apart from shared IAM, HR, Payroll and Accounting. The repo and this Project's audits show more than that.

| Blueprint domain | Already in HandyFlow | Evidence | Recommendation |
|---|---|---|---|
| Rostering, shifts, shift swaps, relief | **Security** has shifts, rotations, shift swaps, posts and site rosters for guards | `MODULE-AUDIT-security*.md` | Build one shared field-workforce engine (sites, posts, shifts, clock-in, worker app). Cleaning is its second user; Security moves onto it later (decision C2) |
| Attendance, geofence, QR at site, worker app | **Security** has device sessions, geofence, QR checkpoints and a guard app on `/api/v1/guard/**` (currently broken: P0-1, no tenant context). **HR** has clock in/out and work schedules | Security audit 1.7, P0-1; HR audit §7 | Reuse the worker login idea, but fix the tenant-context bug in a shared filter first |
| Client portal | **Facilities Management** (`PORTAL_USER`, `/portal/me/sites`, work orders, invoices) and **Security** (token link, broken) | `FmPortalDataController` | Use the FM portal pattern (portal user login, own-client data only), not token links |
| Clients, client sites, service agreements, billing | **Facilities Management**: `FmClient`, `FmSite`, retainer or T&M agreements, GL-posted billing via `AccountingFacade`. **CRM** customers | `facilitiesmanagement/package-info.java` | Clients come from CRM/Customers. Cleaning keeps its own site → building → floor → zone tree, which FM does not have (decision C1) |
| Tender lifecycle, requirement checklist, approvals, bid pack | **Compliance & Tender**: requirements, evidence, immutable SHA-256 packages, three-step approvals, pricing section | `MODULE-AUDIT-compliancetender.md` | Do not build a tender domain in Cleaning. Cleaning supplies the cleaning costing and a priced schedule; Compliance & Tender runs the bid (decision C3). Its P0s (B1–B4, S1) must be fixed first |
| Employees, onboarding, leave, documents, payroll | **HR**: 28.5k lines, leave ledger, onboarding, ER, maker-checker pay runs, EMP201/IRP5 | HR audit | Employee master stays in HR; Cleaning adds a cleaning profile (skills, site authorisations, uniform/PPE). Hours go to HR payroll. HR cannot pay weekly/hourly staff yet (2.1), which blocks this |
| Sectoral wage rules | **HR** `StatutoryRulesService` (national, migration-loaded), **Security** `GradeRate` | HR audit 2.5; Security audit | One shared, effective-dated wage-rule table for all sectors (decision C6), not a third copy |
| Recruitment | `recruiter`, `recruitmentagency` modules | repo package list | Use the existing recruiter module; add a relief pool view in Cleaning |
| Training and certificates | `training`, `trainingprovider` modules | `facilities/package-info.java` mentions Module 4a | Training records stay in Training; Cleaning reads competency status |
| Equipment and assets | `facilities` (building assets), `fleet`, `earthmoving` each have their own | package-info | Cleaning machines (scrubbers, vacuums) are a small register inside Cleaning, as FM decided for its own assets |
| Inventory and procurement | `supplychain` / warehousing, `catalogue`, `ap` | Combinations audit | Products from Catalogue; purchasing through AP/Supply Chain; Cleaning tracks site stock and consumption only |
| Recurring billing, variations | **Contract Billing Plan** (Invoicing billing plans, phase 1 not started) | `HANDOVER-2026-12-06.md` | Cleaning contracts become billing plans. Do not build cleaning-specific invoicing |
| Photo evidence | `evidence` module | FM `allowedDependencies` | All task and inspection photos through Evidence, never base64 in the database (Security P1) |
| PDFs | `HtmlPdfDocumentRenderer` | HR audit §6 | No iText anywhere in Cleaning |
| Branded email | `BrandedMailer` / `CustomerMailer` (planned) | Security re-audit | Client-facing mail uses the tenant's logo and signature |

## 4. Conflicts between the two blueprints

| Topic | Doc 1 | Doc 2 | Resolution in this pack |
|---|---|---|---|
| Number of domains | 18 | 22 in 6 layers | 16 in 5 groups (`CLEANING-02`), after removing what other modules own |
| Delivery plan | 5 phases | 10 releases R0–R9 | 10 releases CL-R0–R9, re-ordered with operations first (`CLEANING-06`) |
| Package layout | Flat, 24 packages | Grouped bounded contexts | One Modulith module `cleaning` with grouped internal packages (doc 2 shape), minus the parts owned elsewhere |
| Tender | "Native Cleaning domain" (D4 in doc 2 as well) | Same | Overruled: Compliance & Tender owns the bid; Cleaning owns the costing |
| Permissions | ~30 fine-grained codes | ~25, different list | Platform convention: `CLEANING_READ/MANAGE/ADMIN` plus 12 specific approval and sensitive-data permissions, plus role templates |
| API envelope | Not given | `{data, meta}` and RFC 7807 errors | Use the existing `ApiResponse` wrapper and `GlobalExceptionHandler`; add `errorCode` to it if missing |
| Starter tier contents | Includes "Quotations and invoices integration" | Matrix gives Starter basic H&S, no training | Tier table in `CLEANING-05` replaces both |
| Meters | Employees, sites | Adds contracts, monthly jobs, storage, AI, API, branches | Active employees (billed) and active sites (soft cap) only; doc 2's own §5.3 warns against charging for records, and jobs and contracts are records |
| Subcontractors | Domain 17 | Layer 4 | Later release (CL-R9) |

## 5. Errors and weak spots

| # | Issue | Where | Effect | Fix |
|---|---|---|---|---|
| E1 | **Overage packs undercut the tiers.** Starter (R499, 10 staff) + 4 packs of 10 extra (4 × R149) = R1,095 for 50 staff; Growth is R1,499 for 50. Per employee, Starter is ~R50, Growth ~R30, Business ~R23, overage ~R15 | Doc 2 §5.3 | Customers buy Starter + packs; Growth features leak or the packs are refused | Base + per active employee by tier; overage only within the tier (`CLEANING-05`) |
| E2 | **Posts and people are mixed up.** "20 cleaners" is used as both positions to fill and staff to employ | Doc 1 §5.3, doc 2 §7.4 | Contracts are priced without leave and absence cover; real headcount is often 8–15% above posts | Cost by post, then apply a cover factor to get headcount (`CLEANING-05` §2) |
| E3 | **Bargaining council bonus missing.** The RBC main agreement (clause 4) gives a bonus of one week's wage × 4.33 | acts.co.za, RBC agreement | Every contract outside KZN is underpriced by about 1/12 of wages, roughly 8% of labour | Add bonus, provident fund and council levies as rule-driven cost lines |
| E4 | **Area C figure is uncertain.** Doc 2 says R30.33/hour; SERR reports R30.00; CMS reports R30.33 | Web sources | A hard-coded number would be wrong in one place or another | Load from the Gazette, two-person approval (rule REG-004) |
| E5 | **Unverified legal claim.** "RBC scope varied effective 3 November 2026 to eight provinces excluding KZN" | Doc 2 §4 | If wrong, the wrong council's terms apply | Confirm from the Gazette before loading; store as rule data, never code |
| E6 | **Tender before operations.** Phase 1 / R1–R3 ship tenders, costing and contracts with no staff or attendance | Both | No sellable product for 3+ releases | Operations-first order (`CLEANING-06`) |
| E7 | **No exit path.** Neither covers losing or ending a contract: demobilisation, staff transfer under LRA s197, return of client assets, final reports | Both | Common in cleaning: contracts change hands at re-tender and staff often move with them | Add demobilisation and s197 staff transfer to Contracts (CL-R6) |
| E8 | **Biometrics are under-specified.** Listed as an attendance method with no POPIA treatment | Doc 1 §5.7 | Biometric data is special personal information under POPIA | Only through an approved provider, Enterprise only, consent and an impact assessment on record (decision C16) |
| E9 | **"Native" duplicates.** D4 (native tender), D6 and D7 accept shared HR and Accounting, but tender, roster, portal and wage rules are built again | Doc 2 §20 | Duplicate data and fixes | See §3 |
| E10 | **No mobile app exists to extend.** The blueprints assume Android, iOS and offline. Nothing in the audits shows a native HandyFlow app; the guard app is an API with a broken auth filter | Security P0-1 | Mobile is the largest single cost and is unplanned | Decide PWA vs native first (decision C7) |
| E11 | **Sensitive status values as free text** risk repeating Compliance & Tender B1 | Doc 2 §16 | Free-text status passes gates | Java enums with DB check constraints on every status |
| E12 | **Dashboard figures without definitions.** Many reports and KPIs, while Security's audit found three completion-rate formulas in three reports | Doc 2 §12.13 says it, doc 1 doesn't | Inconsistent numbers to clients | One metric catalogue in code; every report reads it (`CLEANING-02` §8) |
| E13 | **Leftover web clutter** (image credits like cleanlog.com, siteops.com.au, dribbble.com, tendercraft.ai) in doc 1 | Doc 1 §9, §11 | None; noise | Ignore |

## 6. Gaps neither blueprint covers

| Gap | Why it matters in SA cleaning | Where it lands |
|---|---|---|
| Staff without smartphones or data | Many cleaners share phones or have no data. Supervisor-led attendance and a shared site device (kiosk) must be first-class, not a fallback | Attendance, CL-R1 |
| Language | Field screens in English only will fail. isiZulu, isiXhosa, Sesotho, Afrikaans for the worker app | Field app, CL-R2 (strings ready), translations later |
| WhatsApp and SMS | Rosters and shift changes reach cleaners by WhatsApp in practice | Notifications channel; cost per message passed through |
| Post-based staffing | Contracts specify posts (e.g. "2 cleaners, 06:00–15:00, Floor 3"), not names | Site operations data model |
| Client-supplied vs contractor-supplied consumables | Decides who pays and what is billed | Contract scope field per consumable group |
| Payment delays on government work | Cash flow decides whether a firm can mobilise | Costing: working-capital cost line; reports: debtor days by client |
| Photo evidence showing people | POPIA: photos of client staff or the public | Capture guidance, blur option later, retention rule |
| Uniform and PPE issue and return | Deducted or recovered on exit; BCEA s34 consent needed for deductions | Workforce profile; deductions only through HR with consent |
| Night work and transport | Night shifts need transport or allowances, costed and rostered | Costing and roster rules |
| Public holiday and Sunday premiums | BCEA rates must be costed and paid | Costing and timesheet classification |

## 7. Lessons from other HandyFlow audits that this module must build in
Each was a real finding in another module. Cleaning starts with them as requirements.

| Lesson | Came from | Requirement for Cleaning |
|---|---|---|
| Worker-app filter did not set the tenant | Security P0-1 | Shared field-worker auth filter with an integration test before any field endpoint |
| Status as free text passed a gate | Compliance & Tender B1 | Enums plus DB check constraints |
| Only ADMIN had any permission; no templates | Compliance & Tender S1 | Ship role templates in the first migration |
| One person could give all approvals | Compliance & Tender S4/S5 | Maker-checker enforced server-side; sole-approver exception only by tenant policy and logged |
| UTC day boundaries | Security, HR 3.11 | One SAST clock bean; site time zone for display |
| Lists capped at 100/200 | Security | Server paging and search pickers everywhere |
| iText (AGPL) | HR, Security | `HtmlPdfDocumentRenderer` only |
| Plain-text ID and bank numbers | HR 2.7, Security | No bank data in Cleaning; ID shown masked; read from HR |
| Schedulers run twice on two instances | HR 3.15, CT B8 | Scheduler lease on every job |
| Facades write into modules the tenant lacks | Combinations F2–F7 | Every seam uses `Modules.isOn` and declares skip, fall back or offer |
| Photos as base64 in the database | Security P1 | Evidence module only |
| Zero tests | Security | Testcontainers tests for each release gate |
| Test data in production migrations | Security 1.11 | Seed data only under a dev Flyway location |
