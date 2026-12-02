# Compliance Tender: Phase 0 repository audit (2026-12-01)

Branch audited: `feat/theme-token-phase0` at `85a9b022`. Method: read the code, migrations, permissions and tests. **Nothing was compiled or run**; every status below is from reading. Statuses: EXISTS / PARTIAL / MISSING / DEFECTIVE / NEEDS VERIFICATION.

Source plan: the "Compliance Tender deep-dive" supplied 2026-12-01 (24 engines, 6 phases). Earlier decisions: `TENDER-MODULES-BACKLOG` (7 Oct 2026) and the first-slice decisions quoted in the plan.

## 1. What exists

Backend `compliancetender` is about 8 000 lines: 8 controllers, 16 entities, 16 repositories, migrations V288 to V323, about 30 test classes. Frontend `pages/compliancetender` is about 4 200 lines (dashboard, tenders, tender detail, package page, pricing page, rates, registrations, documents, deadlines). Shared pure modules: `businessreadiness` (requirement evaluator) and `tenderpricing` (price build-up). Client-side twin in `complianceservices` (six `ClientTender*` entities and matching services).

Since the previous audit only five compliancetender frontend files changed (tabs and detail page, theme work). The backend is unchanged.

## 2. The 24-engine matrix

| # | Engine | Status | Evidence in code | Gap against the plan |
|---|---|---|---|---|
| 1 | Supplier business profile | PARTIAL | `TenantDetailsCompanyProfileProvider` (the agreed temporary tenant-level source); `ComplianceRegistration` for CIPC, SARS/TCS, UIF, PSIRA, CSD, cidb, NHBRC | No directors/ownership, B-BBEE fields, versions, approval of sensitive edits, per-tender overrides |
| 2 | Supplier readiness | PARTIAL | `TenderReadinessService` + shared `RequirementReadinessEvaluator`; judged on closing date; document must match type, be verified and unexpired | Per tender only; no tenant-wide readiness by dimension; the eight-state taxonomy not checked |
| 3 | Opportunity discovery | MISSING | none | Sources, adapters, matching |
| 4 | Document intelligence | MISSING | none | Extraction, classification |
| 5 | Requirement engine | PARTIAL | `TenderRequirement` (description, source, status) optionally linked to a versioned catalogue entry | No category, mandatory vs scored, owner, due date, page/clause, per-tender version; statuses differ from the planned lifecycle |
| 6 | Bid/no-bid | MISSING | none | |
| 7 | Submission builder | PARTIAL | Package page, six section types, reusable submission profiles (V315), saved drafts (V320), suggested documents | No per-section owner, status, review or approval; sections are cover letter, company profile, compliance response, key personnel, pricing, supporting documents |
| 8 | Technical proposal builder | MISSING | cover letter and company profile are free text only | |
| 9 | Experience and references | MISSING | none | The October audit found `projects` and `fleet` had no public facade; re-check |
| 10 | Personnel and resources | PARTIAL | `TenderPersonnel` (employee via `HrFacade`, consultant, subcontractor, outside HR) | No CV, qualification, registration or availability checks; no double-booking check |
| 11 | Equipment | MISSING | none | |
| 12 | Pricing | PARTIAL | `TenderPricing` + lines, markups, VAT, CSV export; rates library with supplier CSV import (dry run, price-change log); shared calculator, margin stated as profit/price | No supplier quote comparison, pricing approval, below-cost exception, escalation, preference points (80/20, 90/10) |
| 13 | Evaluation | MISSING | none | |
| 14 | Collaboration | MISSING | none | No assignments, comments, escalation |
| 15 | Approval and governance | MISSING | none; the shared `approvals` module is not a dependency | No maker-checker anywhere |
| 16 | Package and document generation | PARTIAL, strongest area | `TenderPackageService`: immutable versions (unique `(tender_id, version_no)`), manifest, SHA-256 per file and package hash, input fingerprint that flags changes after a build, hash re-check on download, `TenderPackageStorage` abstraction, numbered ZIP, originals kept (no Office-to-PDF) | Not tied to any approval; no file-signature check, no malware scan, no idempotency key |
| 17 | Submission and receipt | PARTIAL (patch 0228) | submission record with method, destination, package hash, receipt file, failed and superseded states | No authorisation step before submitting, no courier tracking, no portal-rejected state, no alert when a receipt is overdue |
| 18 | Addenda and clarifications | MISSING | `CLARIFICATION` exists only as a tender status | |
| 19 | JV and consortium | MISSING | | |
| 20 | Award and handover | PARTIAL | `recordOutcome` (AWARDED, UNSUCCESSFUL, reason, awarded value) | No handover to Contracting or Projects |
| 21 | Pipeline analytics | PARTIAL | `ComplianceDashboard` | No win/loss, cost or margin analytics |
| 22 | Notifications and deadlines | PARTIAL | `ComplianceExpiryScheduler` for registrations, documents, deadlines | No alert on tender closing or briefing dates found |
| 23 | Knowledge and templates | MISSING | profiles and saved drafts only | |
| 24 | Risk, integrity, audit | MISSING | `created_by/updated_by`, `@Version` on `Tender`, submission snapshots | No audit events; module does not use `audittrail` |

Count: 0 fully complete, 11 PARTIAL, 13 MISSING (row 17 moved to PARTIAL by patch 0228).

## 3. Defect register

Priority follows the plan (P0 integrity first).

| ID | Pri | Finding | Evidence | Verdict |
|---|---|---|---|---|
| D1 | P0 | **No server-side gate on submission.** (Addressed in patch 0224: refused unless a reason is given; every requirement line counts until a mandatory flag exists.) `TenderService.transition` moves READY_TO_SUBMIT and SUBMITTED without checking mandatory requirements, readiness or that a ready package exists. The only check is a client-side "Before you submit" dialog. | `TenderService.transition`, `Tender.transitionTo`, `TenderDetailPage.tsx` (`confirmSubmit`) | DEFECTIVE vs plan §Engine 5 |
| D2 | P0 | **Read-only users can build packages and change drafts.** Build, draft save and draft delete are guarded by `COMPLIANCE_READ`. | `TenderPackageController` lines for `POST /tenders/{id}/packages`, `PUT/DELETE /package-draft` | DEFECTIVE. Fixed in the patch that follows this audit |
| D3 | P1 | **Snapshot numbering still `count()+1`.** (Re-assessed: the submit is also guarded by the tender's `@Version` and the global handler turns both guards into a 409, so a double submit is refused cleanly. Package builds now lock the tender row, patch 0226, so concurrent builds take turns.) The unique index `(tender_id, snapshot_number)` turns a race into a 409 and rolls back the submission, so there is no corruption, but the second submitter loses the whole transition. Package versions use `MAX+1` with the same backstop. | `TenderSnapshotService.captureSnapshot`, `TenderPackageRepository.maxVersion`, V291, V314 | PARTIAL. Safe, not graceful |
| D4 | P0 | **Details and personnel stay editable after SUBMITTED.** (Personnel locked in patch 0225. Details left editable on purpose: the authority can change a closing date by addendum, and there is no addendum record yet to hold the change.) Tender details are locked only at AWARDED, UNSUCCESSFUL or WITHDRAWN; personnel add/remove has no status check. Requirements, pricing and packages are correctly locked. The live record then differs from the snapshot. | `Tender.updateDetails`, `TenderPersonnelService` | DEFECTIVE |
| D5 | P0 | **Snapshot is incomplete.** (Company letterhead details and the package file list with hashes and evidence ids are now frozen, patch 0227. Still not frozen: the catalogue requirement version and any rule version.) It freezes tender fields, requirement text and status, personnel, price schedule, readiness and the newest package reference. It does not freeze the company profile or letterhead, the evidence documents chosen (ids, hashes, expiry), the catalogue requirement version, or any rule version. | `TenderSnapshotData` | PARTIAL |
| D6 | P0 | **No maker-checker.** Any user with `COMPLIANCE_MANAGE` can create, price, package and submit alone. | `TenderController` authorities | MISSING |
| D7 | P1 | **No audit trail** (addressed by patch 0229: tender, requirement, personnel, pricing, submission and document actions now write to `audittrail`; package builds keep their own created-by and hash). Original finding: No use of `audittrail`; pricing changes, requirement edits, evidence changes, package builds and submissions leave only log lines and `updated_by`. | grep of module | MISSING |
| D8 | P1 | **Submission is not evidence-based.** (Patch 0228 adds a submission record, V1024: method, destination, time, package id and hash, and a receipt file as the only thing that confirms it. The tender status flip itself is unchanged.) Status flips to SUBMITTED with no method, receipt or package-hash link. Package "changed since build" is recorded but does not block. | `TenderService.transition`, `PackageReference` in the snapshot | DEFECTIVE vs plan §Engine 17 |
| D9 | P1 | **AGPL PDF library still in use.** `itext7-core` 7.2.5 is used by `TenderPdfService`, `PdfPackageMerger` and `TextSectionRenderer`. `pom.xml` says it is being replaced by OpenHTMLtoPDF module by module. `openpdf` is also present. | `pom.xml`, imports | Licence review OPEN. Merge needs a PDF-merge replacement (PDFBox, already pulled in by OpenHTMLtoPDF) |
| D10 | P1 | **Package code never compiled or run when written.** The service Javadoc and the backlog say the package builder, PDF tests and migrations V314 to V323 were authored without Spring, iText or a database. | `TenderPackageService` Javadoc; `TENDER-MODULES-BACKLOG` §2 | NEEDS VERIFICATION: run Maven and `HandyFlowApplicationTests` |
| D11 | P1 | **Coarse permissions.** One family, `COMPLIANCE_READ/MANAGE/ADMIN`, for registrations, documents, tenders, pricing and packages. No data scope; no external-consultant limit. | V590, controllers | PARTIAL |
| D12 | P2 | **Logo SSRF.** Closed in this module: only `data:` URIs are decoded, an http(s) URL is never fetched. The backlog lists 8 other PDF services that still have a URL fallback. | `TenantLetterheadProvider.logoBytes`, `TenderPdfService.decodeLogoBytes` | FIXED here; other modules open |
| D13 | P2 | **File checks.** Package validation covers size, name and PDF health. No file-signature (magic byte) check against the declared type; no malware scan. | `PackageValidator` | PARTIAL |
| D14 | P2 | **Tender deadlines not scheduled.** The expiry scheduler covers registrations, documents and deadline rows; no alert for closing, briefing or site-inspection dates was found. | `ComplianceExpiryScheduler` | NEEDS VERIFICATION |
| D15 | P2 | **Duplicate tender logic.** `complianceservices` carries six `ClientTender*` entities that mirror tender, requirement, personnel, pricing and snapshot. Shared pure modules limit the drift (readiness, pricing). The snapshot race (D3) exists on both sides. | `complianceservices/domain/model` | By design (Part 8) but conflicts with the new plan's "one shared BusinessSubject". Needs a decision |
| D16 | P2 | **No preference-point calculator.** `TenderPriceCalculator` builds a price (cost, markup, VAT). It has no 80/20 or 90/10 points and no effective-dated rules. | `TenderPriceCalculator` | MISSING |

Plan items checked and found already fine: tenant scoping on repositories (`findByIdForTenant`), catalogue ownership check when attaching a requirement, document ownership check when choosing package documents, `@Version` on `Tender`, unique tender number per tenant, hash re-check on download, pricing hidden from snapshots for users who cannot manage tenders.

## 4. First-slice decisions (October 2026) against the code

| Decision | Code | Verdict |
|---|---|---|
| Tenant's own tenders first | `compliancetender` is the tenant side; client side is separate | Matches |
| Sections 1, 2, 4, 6, 7 approved for the first package slice | Catalogue has six section types with different names (see §2, row 7) | NEEDS CONFIRMATION: the numbering comes from a document not in the repo; mapping to the six types is unconfirmed |
| Temporary tenant-level `CompanyProfileSource` | `CompanyProfileProvider` / `TenantDetailsCompanyProfileProvider` | Matches |
| Reusable named profiles with per-tender overrides | Profiles exist (V315); per-request overrides in `BuildTenderPackageRequest` | Matches; overrides are per build, not stored on the tender |
| 25 MB / 15 file cap withdrawn | Limits come from the profile and `systemMaxFileBytes` | NEEDS VERIFICATION of defaults |
| No Office-to-PDF in V1, originals kept | Originals are kept and listed in the ZIP | Matches |
| `TenderPackageStorage`, profiles, validation, manifest, SHA-256, real-PDF merge | All present | Matches (unrun, see D10) |
| No first-slice `BusinessSubject` migration | None added | Matches |

## 5. Proposed implementation order

Nothing below is built yet unless stated.

**Slice A, integrity fixes (no new decisions needed)**
1. D2 permission fix (done in the next patch).
2. D1 server-side gate: refuse READY_TO_SUBMIT and SUBMITTED while any requirement is not satisfied or not applicable, while no ready package exists, or while the newest package is out of date.
3. D4 lock details and personnel once SUBMITTED.
4. D3 graceful numbering: lock the tender row, then allocate the snapshot number and package version.
5. D5 extend the snapshot (company profile, evidence ids and hashes, requirement version).

**Slice B, evidence of submission (small migration)**
6. A `TenderSubmission` record (method, destination, time, person, package id and hash, confirmation, receipt evidence) and statuses READY, AUTHORISED, SUBMITTED, RECEIPT_CONFIRMED, FAILED. SUBMITTED on the tender follows it.
7. D7 audit events through `audittrail`.

**Slice C, governance (needs decisions below)**
8. Approvals through the shared `approvals` module: pricing and final package, approval tied to the package hash, invalidated by a new package.
9. Granular permissions.

**Later phases** follow the plan: requirement model upgrade, opportunities and bid/no-bid, builder sections, pricing depth, addenda, JV, analytics.

## 6. Decisions needed from you

1. **BusinessSubject.** The plan wants one shared subject model for tenant and client; the 7 Oct decision kept parallel `ClientXxx` entities. Keep parallel (cheaper, already built) or unify (large refactor)? Recommendation: keep parallel; share pure rules; apply every fix in Slice A to both sides.
2. **Mandatory requirements.** To block submission we need a "mandatory" flag on a requirement. Proposal: add it with default true.
3. **Who may approve.** Which existing role approves pricing and the final package: Tender Manager and a director, with the preparer excluded?
4. **PDF library.** Move package merging off iText to PDFBox (licence), yes or no, and when?
5. **Section numbering.** Confirm how the approved sections 1, 2, 4, 6, 7 map to the six section types.

## 7. Not verified

No compile, no tests, no database, no browser. Statuses are from reading code. Run `mvn test` on `compliancetender`, `tenderpricing`, `businessreadiness` and `HandyFlowApplicationTests` (migrations V288 to V323) before relying on any PARTIAL above.


### Patch 0229 note (audit events)
Actions are written through `TenderAuditLog` to the shared append-only trail, in the caller's transaction, so an action whose record cannot be written does not happen. Tender, requirement, personnel, pricing and submission actions are filed against the tender; document actions against the document. Status changes carry any submit-anyway reason. Not covered: package builds (already immutable and hashed) and the parallel `complianceservices` client-tender side.


### Patch 0230 note (preference points)
Added `PreferencePointRules` (80/20 up to R50m, 90/10 above, none under R30 000; B-BBEE levels 1-8; price points never below zero) and a stateless `POST /api/v1/compliance/preference-points` calculator. Nothing is stored. The thresholds and tables follow the PPPFA 2022 Regulations as I understand them and are not verified against the gazette; check them before relying on the figures. Specific-goals scoring is supported by passing the points directly. No screen yet.


### Patch 0231 note (tender date alerts)
`TenderDateAlertScheduler` runs at 07:15 daily and sends one message per company to its admins: closing dates at 7, 3, 1 and 0 days (and once the day after a missed closing), briefings and site inspections at 3, 1 and 0 days, for tenders still being prepared. It keeps no state: it fires only on those exact days, so nothing is sent twice. Two new notification types, `TENDER_DATE_APPROACHING` and `TENDER_DATE_CRITICAL`. Alerts go to company admins only, not the tender's own team, and a changed date is picked up automatically. Same single-instance caveat as the expiry scheduler (use a JDBC job store if several instances run).


### Patch 0232 note (file signature checks)
`FileSignatureRules` reads the first 1 KB of an upload and refuses a file whose contents do not match its name (a program renamed .pdf, a PNG called .pdf), a program of any name, unrecognised content, and extensions outside pdf/png/jpg/jpeg/doc/docx/xls/xlsx. Applied to compliance document uploads and tender receipts (receipts: PDF, PNG, JPEG only). **Not** a virus scan: a well-formed file with hostile content still passes, so a scanner remains an open gap. Not yet applied to the client-side tender uploads in `complianceservices`, nor to files added to a tender package from other modules' evidence.


### Patch 0233 note (preference points screen)
A "Preference points" card on the tender page, below pricing. It starts from the tender's estimated value, takes our price, the lowest price if known, and either a B-BBEE level or the points the tender document gives for specific goals, then asks the server to score it. Nothing is saved.


### Patch 0234 note (client side: file checks and date alerts)
The file-signature rules and the tender date rules moved from `compliancetender` into `shared` so the practice side (`complianceservices`) can use the same code; nothing else about them changed. Client compliance document uploads are now checked by their contents, and `ClientTenderDateAlertScheduler` (07:20 daily) warns practice admins about client tenders' closing, briefing and site inspection dates on the same days as the company-side alerts. Not covered: the client portal's own upload path, which already has its own checks, and a virus scan.


### Patch 0235 note (client side: gate, personnel lock, audit)
The practice side now has the same safeguards as the company side, where they apply:
- **Submission gate:** moving a client tender from Ready to Submitted with a requirement still Missing or unreviewed is refused (409) unless a written reason of 10+ characters is given; the reason is kept in the snapshot and the audit trail. The screen shows what is open and a "Submit anyway" box. There is no package check because client tenders have no package builder.
- **Personnel lock:** key personnel can be added or removed only while the tender is being prepared (server and screen).
- **Audit trail:** client tender create, status and outcome changes, requirement add and status change, personnel add and remove, and pricing settings and lines are written through `ClientTenderAuditLog`, filed against the client tender. Document actions already have their own event log.
- **Not applicable:** the package lock (no packages) and the pricing lock (the client pricing service already refused edits after submission).
- A small `AuditDetails` helper moved to `shared`, and `TenderAuditLog.details` now delegates to it.


### Decisions received 2026-12-01 (recorded)
1. Client-side tender entities stay parallel to the company side; shared capabilities (business profile, readiness, evidence) are reused, no shared BusinessSubject now.
2. Tender requirements get `mandatory` (default true) and a separate `disqualifying` flag.
3. Pricing approval (Commercial Manager) is separate from final package approval (Authorised Final Approver); the preparer cannot approve their own pricing; client approval is required before submission.
4. Package merging moves from iText (AGPL) to Apache PDFBox.
5. First-slice sections stay numbered 1, 2, 4, 6, 7 (Company Profile, Supplier Registrations, Technical Proposal, Personnel, Equipment and Resources); 3 and 5 are deferred; pricing is a separately approved component, not a section.

### Patch 0236 note (mandatory and disqualifying requirements, decision 2)
- **Migration V1025** adds `mandatory` (default true, so every existing line stays mandatory) and `disqualifying` (default false) to `tender_requirements`. Check the number against any newer migration on your side.
- **Submission gate, changed from 0224:** a mandatory line that is Missing or unreviewed, or a disqualifying line that is unmet, now **blocks** submission and cannot be overridden with a reason. Package problems (none built, draft, out of date) stay overridable with a written reason. Open optional lines only produce a note.
- **Package validation:** a package built while mandatory or disqualifying lines are open is a draft and is never marked submission-ready; the plan shows a warning saying why.
- **Not downgraded silently:** `PUT /api/v1/compliance/tenders/requirements/{id}/flags` needs a reason of 10+ characters to make a mandatory or disqualifying line less strict; every change is written to the audit trail (`TENDER_REQUIREMENT_FLAGS_CHANGED`, with before, after and reason). Changes are refused once the tender is submitted.
- **Snapshots and staleness:** the submission snapshot records both flags. The package fingerprint includes them only when they differ from the defaults, so existing packages do not suddenly look out of date.
- **Screen:** badges on each requirement, a "Rules" editor, checkboxes when adding a line, and a red "cannot be submitted yet" box listing what blocks.
- **Not done:** the same flags on the client-side requirements (`complianceservices`), the final-approval step that also depends on them (comes with the approvals work), and who may relax a flag beyond the existing manage permission.

## Patch 0237: package merging moves from iText to Apache PDFBox 3 (decision 4)

**Done**
- `PdfPackageMerger` (inspect, merge, image pages, "Page X of N") now uses PDFBox 3 (Apache-2.0). No iText import is left in the merge path. The storage, manifest and SHA-256 design is untouched; callers and the `Inspection`, `Merged`, `Options` records are unchanged.
- Limits (`PdfPackageMerger.Limits`, defaults 100 MB per file, 2,000 pages per file, 5,000 pages per package, 100 megapixels per image). Over a limit the file is refused by name; an oversized or too-long PDF inspects as UNREADABLE.
- Encrypted PDFs: a password to open is refused as ENCRYPTED. A PDF with only an owner password opens, and is merged only if its permissions allow assembly; otherwise it is refused as ENCRYPTED. We do not strip a restriction its owner set.
- Page size, crop box and rotation are copied per page. Page numbers are drawn along the visible bottom edge, including on rotated pages.
- Metadata: the combined file records HandyFlow as producer and creator with a creation date. Titles and authors of the inputs are not copied; they would describe the wrong document. Digital signatures on an input do not survive a merge.
- `pdfbox.version` (3.0.5) is declared in `pom.xml`. `itext7-core` stays: about 24 other files across other modules still use it.
- Tests rewritten on PDFBox with a shared `PdfTestFiles` helper: mixed page sizes, rotation, many files, a 1,000-page package, empty, corrupt and truncated files, no-page PDFs, encrypted and owner-only PDFs, size, page and pixel limits, and image pages.

**Not done, and why**
- `TextSectionRenderer` (draws text sections as designed pages) still uses iText layout. PDFBox has no layout engine, so moving it means rendering HTML with openhtmltopdf, which is already a dependency. That is a separate change and visual output needs a look. Until then the compliance tender module still has iText in the build; the AGPL concern is not closed for it. `TenderPdfService` is the same.
- Nothing was compiled or run. Maven Central was unreachable here, so the code follows the PDFBox 3.0 API from its documentation. The first Maven run is the check; expect small API fixes.
- Dependency tree and licence check must be run on your machine: `mvn dependency:tree -Dincludes=org.apache.pdfbox,com.itextpdf` and confirm pdfbox, fontbox and xmpbox resolve to one 3.x version. If openhtmltopdf brings a different 3.x, change `pdfbox.version` to match.

## Patch 0238: approvals (decision 3), company side

**Built**
- Three approval steps on a tender, each with its own permission: pricing approval (`COMPLIANCE_PRICING_APPROVE`, Commercial Manager), technical response review (`COMPLIANCE_TECHNICAL_REVIEW`, Independent Reviewer) and final package approval (`COMPLIANCE_PACKAGE_APPROVE`, Authorised Final Approver). Migration V1026 adds the permissions with metadata (second person required) and grants them to ADMIN.
- Every decision is a row in `tender_approvals` with a fingerprint of exactly what was approved. Rows are never edited except to mark them INVALIDATED or SUPERSEDED, so the table is the history. Each decision is also written to the audit trail.
- What each approval covers: pricing is the price schedule. Technical review covers the tender details, the requirement responses and the key personnel. The final approval covers the built package (its id and SHA-256), everything it was built from, and the pricing and technical approvals it rests on.
- An approval counts only while its fingerprint still equals today's. It is checked whenever approvals are read, given, or checked at the submission gate, and an ended approval is recorded as INVALIDATED with the reason. Ending a pricing or technical approval ends the final approval too. This does not depend on each edit remembering to say so; the trade-off is that the INVALIDATED row is written the next time approvals are looked at, not at the instant of the edit.
- Preparer cannot approve: pricing, whoever created or last changed the price schedule or any line; technical review, whoever created or last changed the tender record or built the package; final, whoever built the package. The role is also required, and `COMPLIANCE_ADMIN` or `COMPLIANCE_MANAGE` alone does not give it.
- Final approval needs a package that is ready and current, plus current pricing (when the tender needs a price) and technical approvals.
- Submission gate: a missing, rejected or ended approval is a blocker that cannot be overridden, like the mandatory-requirement blockers. A high readiness score plays no part. When the tender is submitted, the audit entry carries the approved package id, its SHA-256 and the approvals it rests on.
- `tenders.approvals_required` (default true). Tenders that existed when V1026 ran are set to false so work in progress is not suddenly blocked; an administrator can switch it on, and switching it off needs a reason. Both are audited.
- Screen: an Approvals card on the tender page with Approve and Reject (reject needs a reason).

**Interpretations to confirm**
1. "Prepared by the assigned Pricing Officer" is taken as whoever created or last changed the pricing. There is no separate "assigned Pricing Officer" field; if you want one, it is a small addition.
2. "Independent Reviewer" independence is judged against the tender record and package authors only. Edits to individual requirements and personnel rows are not tracked per person, so a reviewer who edited only those can still review.
3. A small firm with one director may not be able to staff all three roles. The separation rule is strict by design; the switch above is the escape hatch, with a reason on the audit trail.

**Not done**
- Client submission approval by the client's authorised representative. It belongs to the client-tender flow in `complianceservices` (the bureau preparing for a client), not to a company bidding for itself. It follows once these rules are confirmed, and will reuse `TenderApprovalRules`.
- Nothing was compiled or run (no Maven here). The rules were run in a scratch harness and the new frontend tests and lint pass.

## Patch 0239: client approval before a client tender is submitted (decision 3), `complianceservices`

**Built**
- The client's authorised representative approves, in the client portal, what is about to be submitted on their behalf. The practice's own staff cannot give it.
- Who counts as the authorised representative: a portal user with an active grant for that client whom an administrator (`COMPLIANCE_SERVICES_ADMIN`) has named. The flag is on the grant (`compliance_portal_grants.authorised_representative`), cannot be set on an invite that has not been accepted, is cleared when access is revoked, and each change is audited. Staff see it, and the toggle, on the client's Portal tab.
- What the approval covers: a fingerprint of the tender's details, requirements and where each stands, key personnel, and the whole price schedule. It counts only while today's fingerprint equals it. It is checked whenever the approval is read, decided or checked at the gate; a changed tender ends it (INVALIDATED, with the reason, kept in the history) and the client is asked again. A rejection needs a reason of at least 10 characters.
- The client can decide only once the practice has finished its review (INTERNAL_REVIEW or READY_TO_SUBMIT), so they are never asked to approve work that is still moving.
- Submission gate: a missing, rejected or ended client approval blocks submission and cannot be overridden. A high readiness score plays no part. The submit audit entry records who at the client approved, when, and which version.
- The decision row keeps the person's name and email as they were at the time, so the record reads the same if the portal account changes later.
- `client_tenders.client_approval_required` (default true). Tenders that existed when V1027 ran are set to false so work in progress is not suddenly blocked. An administrator can switch it on; switching it off needs a reason, and both are audited.
- Screens: a Tenders section in the client portal (approve or reject, with what the client is approving); a Client approval card on the practice's client tender page (status only); the authorised-representative control on the Portal tab.

**Interpretations to confirm**
1. "Authorised" is the practice naming one of the client's portal users. There is no check against a company resolution or a signed mandate; if you need one, the practice should keep it on file against the grant.
2. More than one portal user can be named. Any of them can approve; the record shows which.
3. The client's approval is separate from the practice's own internal approvals. The three company-side steps (pricing, technical review, final package) are not yet on the client-tender side. Client tenders have no built package, so the final package step needs a decision on what is being approved there.

**Not done**
- Nothing was compiled or run (no Maven here). The new frontend tests and lint pass.
- The portal has no notification when a tender is ready for the client's approval; the representative sees it on opening the Tenders section.

---

## Patch 0240 — iText removed from the Compliance Tender module

- `TextSectionRenderer` (cover letter, company profile and the other text sections) and `TenderPdfService` (the Tender Summary PDF) are now written as escaped HTML and printed with OpenHTMLtoPDF on PDFBox, the same route as the platform's shared `HtmlPdfDocumentRenderer`. No iText import remains anywhere under `compliancetender` (main or test). Together with patch 0237 this closes the AGPL exposure **for this module**.
- `itext7-core` stays in `pom.xml`: about 24 main files in other modules still use it. Moving those is a separate job and is not part of this patch.
- Behaviour kept: letterhead, teal rule, "Re:" line and closing date on the cover letter, "Label: value" facts table and "## " headings on the company profile, running company header from page 2, footer with company · tender · section and the page number, tender summary tables and the pricing block with its internal-use warning. A person's text is escaped, never changed. A bad or non-PNG/JPEG logo is dropped and the company name shown alone.
- Changed on purpose: the tender summary footer now reads "Page N of M" and carries the tender number; the logo is accepted only as PNG or JPEG up to 2 MB and 16 million pixels.
- **Not verified.** Nothing here was compiled or run (no Maven in the sandbox), and the pages have not been looked at. First `mvn test` on `TextSectionRendererTest` and `TenderPdfServiceTest` is the check, then open one cover letter, one company profile and one summary and compare them with an iText-era copy. Likeliest trouble spots: `@page` margin boxes (`@top-left` suppressed by `@page :first`), the shaded rows in the facts table, and long table cells splitting across pages.
- Test change: `TenderPdfServiceTest.text()` reads with PDFBox's `PDFTextStripper` and collapses whitespace, so wrapped lines still match.

---

## Section-type catalogue: six in the code, seven in the plan (decision 5)

**Discrepancy, recorded and not resolved.** The approved first slice names sections 1, 2, 4, 6 and 7, with 3 and 5 deferred. `SectionCatalogue.v1()` has **six** types (ADR-005 decision 1). The plan's numbering therefore cannot be mapped one-to-one: section 7 has nothing to land on.

| Code order | Key | Title | Sort |
|---|---|---|---|
| 1 | `COVER_LETTER` | Cover letter | 10 |
| 2 | `COMPANY_PROFILE` | Company profile | 20 |
| 3 | `COMPLIANCE` | Compliance response | 30 |
| 4 | `KEY_PERSONNEL` | Key personnel | 40 |
| 5 | `PRICING` | Pricing schedule | 50 |
| 6 | `SUPPORTING_DOCUMENTS` | Supporting documents | 60 |

Reading the plan numbers against this order gives 1, 2, 4, 6 as above and leaves 7 unmatched; 3 (compliance response) and 5 (pricing) line up with the deferred ones. That matches the decisions only by coincidence of position, so it is **not** treated as confirmed.

Rules until the user settles it:
- Existing identifiers (`key` values and `sort` values) are never renumbered or renamed.
- A seventh type, once defined, is added as one more `SectionCatalogue` entry with a new key and the next free sort value, not inserted in the middle.
- Pricing stays a separately approved component (patch 0238), whatever number it ends up with.

**Needed from the user:** the title of plan section 7, and the source document for the numbering (it is not in the repo).

---

## Patch 0242 — mandatory and disqualifying flags on client tender requirements

Mirrors patch 0236 on the practice side (`complianceservices`), so decision 2 now holds on both sides.

- `V1028__client_tender_requirement_flags.sql`: `mandatory` (default TRUE) and `disqualifying` (default FALSE) on `client_tender_requirements`. Existing lines become mandatory.
- `ClientTenderGateRules.assess(...)` replaces `issues(...)`: an open mandatory line or an unmet disqualifying line is a blocker; an open optional line is only a note. `ClientRequirementFlagRules` needs a written reason (10+ characters) to make a line less strict; every change is audited (`CLIENT_TENDER_REQUIREMENT_FLAGS_CHANGED`). Snapshots record the flags.
- `PUT /api/v1/compliance-services/tenders/requirements/{id}/flags` (COMPLIANCE_SERVICES_MANAGE / ADMIN). The requirement list shows Mandatory/Optional and a "Rules" editor.
- **Behaviour change to confirm:** on the client side an open requirement used to be overridable with a written reason. Existing lines are now mandatory, so an open one blocks submission outright, as it does on the company side. Practices that relied on the override must mark the line optional (with a reason) first. The "Submit anyway" box on the client tender page is removed because nothing on that side can be overridden any more.
- Not verified: no Maven run; the pure gate rules were scratch-run. Frontend lint shows only the 6 `any` errors that were already there; tsc shows only the 2 known `TanksTab.tsx` errors.

---

## Patch 0243 — the client is told when a tender waits for their approval

- When a client tender moves to **Internal review** or **Ready to submit** and the client's approval is still owed, `ComplianceContactNotifier.tenderAwaitingApproval` sends one email to each active, authorised-representative portal user for that client. It names the tender number and name only, never the price or contents, and points to the client portal. New type `COMPLIANCESERVICES_TENDER_APPROVAL_DUE` (email only).
- Sent after the save commits and never able to undo it; a failure is logged. Nobody is emailed when no representative has been named, when the tender is already approved, or when approval is switched off for it.
- Not built: a reminder if nothing happens, or a notice to the practice when the client decides. Say if wanted.
- Not verified: no Maven run, no real email sent. Check one end to end on a test tenant.

---

## Patch 0269 — preference points checked against the Treasury texts

Checked on 2 December 2026 against the Preferential Procurement Regulations, 2017 and 2022 (National Treasury) and the 2017 SBD 6.1 form.

- **Verified:** 80/20 applies up to and including R50 million (VAT included) and 90/10 above. The 2017 B-BBEE level tables are 20, 18, 14, 12, 8, 6, 4, 2 under 80/20 and 10, 9, 6, 5, 4, 3, 2, 1 under 90/10.
- **Fixed:** the 90/10 table was the 80/20 table halved, which is wrong for levels 3 and 4 (7 and 6 instead of 6 and 5). It is now an explicit table.
- **Fixed:** the R30 000 floor came from the 2017 Regulations; the 2022 Regulations have no lower limit. `systemFor` now returns 80/20 for any positive value up to R50 million. Under R30 000 the screen shows a note that many organs of state buy by quotation, instead of refusing to calculate.
- **Still to know:** the 2022 Regulations score "specific goals" set in each tender document, not B-BBEE levels. The level tables are kept for documents that still use them; otherwise enter the document's own points. This rests on the Treasury texts as read; check the tender document, which always wins.
- Not verified: no Maven run; the test file was updated but not run.

---

## Patch 0270 — a real virus scanner behind the existing hook

- `ClamAvDocumentScanner` sends each file to a ClamAV daemon (clamd) with INSTREAM. Off by default: set `DOCUMENTS_SCAN_PROVIDER=clamav` (and `CLAMAV_HOST`, `CLAMAV_PORT`). With the default `none`, nothing changes and files are still recorded as SKIPPED.
- An unreachable or confused scanner returns ERROR, never CLEAN. Turn on `documents.scan.required=true` only once clamd is running, because it then refuses uploads when the scanner cannot be reached.
- Not decided here: where clamd runs (a container beside the platform is the usual choice) and the clamd 25 MB default stream limit against our 10 MB upload cap.
- Not verified: no Maven run and no real clamd. `ClamAvDocumentScannerTest` uses a fake local socket; do one EICAR upload against a real daemon.
