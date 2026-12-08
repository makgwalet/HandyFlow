# HandyFlow Cleaning: specification pack (8 Dec 2026)

**Status: planned, not started. Do not build until the prerequisites in `CLEANING-06` are done and the decisions in `DECISIONS-cleaning.md` are answered.**

## What this is
The user supplied two blueprints for a new industry module, HandyFlow Cleaning (a management system for contract and domestic cleaning companies):
1. *Complete Module Strategy & Product Blueprint* (18 domains, 5 phases).
2. *Master Product, Business & Technical Architecture Blueprint* (22 domains, 10 releases, API catalogue, rule catalogue).

This pack is a review of both, set against what the HandyFlow repo and this Project's audits already contain. It merges them into one plan that can be built later. Where the blueprints and the existing platform disagree, the pack follows the platform and says why.

## Files
| File | What it holds |
|---|---|
| `CLEANING-00-INDEX.md` | This page |
| `CLEANING-01-ANALYSIS.md` | Review: verdict, what is good, conflicts between the two blueprints, errors, gaps, overlap with existing modules |
| `CLEANING-02-PRODUCT-SPEC.md` | Scope, business models, the 16 domains (MVP and later), roles, main user journeys, screens |
| `CLEANING-03-ARCHITECTURE.md` | Where the module sits, what it reuses, package layout, data model, events, API, field app and offline, security |
| `CLEANING-04-BUSINESS-RULES.md` | Rule catalogue with IDs, severity and the test that proves each |
| `CLEANING-05-COSTING-AND-PRICING.md` | The contract costing engine (customer pricing) and HandyFlow's own subscription tiers |
| `CLEANING-06-ROADMAP-AND-RISKS.md` | Prerequisites, release plan with gates, test plan, risk register |
| `DECISIONS-cleaning.md` | Decisions needed, each with a recommendation |

## The five points that matter most
1. **Do not build a second copy of things HandyFlow already has.** Security (guarding) already has sites, shifts, rostering, clock-in with geofence, a worker phone app, QR checkpoints, a client portal and sectoral-wage payroll. Facilities Management already has clients, sites, service agreements, GL-posted billing and a portal. Compliance & Tender already has the tender lifecycle. HR has employees, leave, attendance and payroll. Cleaning should own only what is specific to cleaning.
2. **Build operations first, tenders later.** Both blueprints start with tenders and costing. A small cleaning firm cannot use the product until it can roster staff, record attendance and prove the work was done. The tender lifecycle already exists in Compliance & Tender.
3. **Several prerequisites sit in other modules.** HR cannot yet pay weekly or hourly staff (HR audit 2.1). Compliance & Tender has open P0 bugs. Contract billing phase 1 is not started. The Security worker app has a tenant-context bug that a Cleaning app would inherit. These come first.
4. **Wage rules are effective-dated data, never code.** The 2026 Area A rate (R33.27/hour from 1 March 2026) is confirmed. The Area C figure differs between sources. The blueprints also leave out the bargaining council's annual bonus, which changes every contract price.
5. **The proposed subscription prices undercut themselves.** Starter plus overage packs costs less than Growth for 50 employees. The pack proposes base + per active employee instead, the same model now proposed for HR, Security and Earthmoving.

## Sources used
- The two user blueprints (uploaded 8 Dec 2026).
- Project docs: `MODULE-AUDIT-security-2026-12-07.md`, `MODULE-AUDIT-security.md`, `MODULE-AUDIT-hr.md`, `MODULE-AUDIT-compliancetender.md`, `MODULE-COMBINATIONS-AUDIT.md`, `HANDOVER-2026-12-06.md`, `MODULE-AUDIT-earthmoving.md` (pricing pattern), `DECISIONS-agriculture.md` (format).
- Repo (synced source): `facilitiesmanagement/package-info.java`, `FmSiteController`, `FmServiceAgreementController`, `FmPortalDataController`, `facilities/package-info.java`.
- Web: 2026 Sectoral Determination 1 (Government Gazette 54075, 3 Feb 2026) as reported by acts.co.za, CMS, SERR and WageIndicator; RBC main collective agreement clause 4 (acts.co.za).

## Not verified
- No code was read beyond the files listed. The overlap map in `CLEANING-03` comes from audits and package descriptions, not from a fresh code audit. A code audit is step 1 of the roadmap.
- The Area C wage (R30.33 or R30.00), the RBC scope change said to take effect 3 Nov 2026, and the bargaining council levies and provident fund terms were not confirmed from the Gazette itself.
- No price was tested with customers.
