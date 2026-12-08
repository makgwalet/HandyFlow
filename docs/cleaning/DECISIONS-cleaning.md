# HandyFlow Cleaning: decisions (8 Dec 2026)

Status: all open. Each has a recommendation so the answer can be "go with your recommendations". C1–C9 change the architecture and should be settled before CL-R0. The rest can wait for their release.

| # | Question | Recommendation | Needed by |
|---|---|---|---|
| C1 | Separate `cleaning` module, or a soft-services line inside Facilities Management? | **Separate module.** FM is asset maintenance; Cleaning is labour deployment with wage costing. Clients come from CRM in both. Accept two site registers for tenants who run both; revisit a shared client-site reference later. | CL-R0 |
| C2 | Build a shared field-workforce engine (posts, shifts, clock-in, worker login, timesheets) that Security later moves onto? | **Yes.** Cleaning uses it from day one; Security moves in its own project. If no: build inside Cleaning with the same shapes. | CL-R0 |
| C3 | Tender lifecycle in Cleaning (blueprint D4) or in Compliance & Tender? | **Compliance & Tender.** Cleaning provides the costing, priced schedule and staffing plan, and receives the award. | CL-R5 |
| C4 | Payroll: Cleaning calculates pay, or only sends approved hours? | **Only approved hours to HR payroll** (blueprint §20.1 q3). No third payroll engine (HR and Security already have two). | CL-R2 |
| C5 | Employee master | **HR.** Cleaning keeps a cleaning profile linked by employee id; minimal own record only when HR is off. | CL-R1 |
| C6 | Wage rules: Cleaning table, or one shared table for all sectors? | **One shared, effective-dated table** used by HR, Security and Cleaning, two-person approval, platform-admin screen. | CL-R5 (hour classes in CL-R2) |
| C7 | Field app: PWA or native Android/iOS? | **PWA first** with offline outbox; native only if pilots show it failing. | CL-R2 |
| C8 | Workers without phones (blueprint §20.1 q1) | **Supervisor register and shared site device are first-class from CL-R1.** Personal login optional per worker. | CL-R1 |
| C9 | Subscription model | **Base + per active worker** (`CLEANING-05` §2.2), active = rostered, clocked in or on a job that month; site soft caps; 20% HR bundle discount. | Before sale |
| C10 | Public booking page for domestic customers (§20.1 q2) | **Later (after CL-R4)**, as an optional page using Invoicing quotes and online payment if the platform has it. | CL-R4+ |
| C11 | Multiple legal entities in one tenant (§20.1 q4) | **Enterprise only, after HR supports entities** (HR audit 3.13). | CL-R9 |
| C12 | Clients define their own inspection templates (§20.1 q5) | **Yes, as a proposed copy the tenant approves** (QUA-005). | CL-R3 |
| C13 | Direct client system integrations (§20.1 q6) | **Enterprise, via API and webhooks**; no custom connectors before CL-R9. | CL-R9 |
| C14 | Tender discovery from public portals at launch (§20.1 q7) | **No.** Manual capture in Compliance & Tender first; check each portal's terms before any feed. | — |
| C15 | Location data | **Only at clock-in/out and evidence capture, never continuous**; site policy off / record / require; kept 13 months then aggregated. | CL-R2 |
| C16 | Biometric attendance | **Only through an approved provider that returns a match result**, Enterprise add-on, worker consent and impact assessment on file; HandyFlow stores no templates. | CL-R9 |
| C17 | Release order | **Operations first** (`CLEANING-06` §3), not tenders first as in both blueprints. | Now |
| C18 | Cover factor default | **1.10** tenant default, override per costing with reason; never below 1.00. | CL-R5 |
| C19 | Supervision of sole-owner firms (maker-checker) | **Allow sole approver only when the tenant has one user with the approval permission**, logged on every use; switching it on needs re-confirmation yearly. | CL-R0 |
| C20 | s197 staff transfer on contract change | **Support in demobilisation and mobilisation** (list of transferring staff, carried-over service dates via HR). Wording reviewed by a labour adviser. | CL-R6 |
| C21 | Photo retention | **Tenant setting, default 24 months**, longer for incident evidence. | CL-R2 |
| C22 | Where Cleaning sits in the menu for tenants with Security or FM too | **Own top-level menu item**; shared field app shows only modules the worker is deployed in. | CL-R1 |

## Questions the blueprints asked, answered above
Doc 2 §20 D1–D15: kept except D4 (tender, see C3), D5 refined (C4), D9 refined (C6), D13 changed (C9), D11 kept with PWA (C7). Doc 2 §20.1 questions 1–7: C8, C10, C4, C11, C12, C13, C14.
