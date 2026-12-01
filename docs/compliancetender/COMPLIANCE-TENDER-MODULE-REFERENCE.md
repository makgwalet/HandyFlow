# HandyFlow Compliance Tender module: complete reference

1 Dec 2026

Read this with `COMPLIANCE-TENDER-AUDIT-2026-12-01.md`, which holds the defect register, the decisions and a note per patch. This file describes the module as it stands after patch 0243.

## 1. Overview

Compliance Tender helps a company prepare, check, approve, submit and track bids for public and private tenders. It keeps the company's own compliance paperwork (registrations, documents, deadlines), judges each tender's requirements against that paperwork, prices the bid, builds the submission package, takes the bid through approval, and records what was actually handed in.

**What it owns**

- Compliance registrations (CIPC, SARS, CSD, cidb, PSIRA and similar), documents, deadlines and tracked requirements.
- Tenders: details, status, requirements, key personnel, pricing, rates library, outcome.
- The submission package: section choice, text sections, merged PDF, manifest, versions, saved draft, submission profiles.
- Approvals: pricing, technical review and final package.
- The submission gate, the submission record with receipt, and the frozen submission snapshot.
- Preference point calculator (80/20 and 90/10).
- Nightly alerts for expiring registrations and for tender closing, briefing and site inspection dates.

**What it does not own**

- Employees. Key personnel are referenced from HR, not copied (external people are entered by name).
- Files. Documents and packages go through the platform's file storage port.
- Notifications and the audit trail. Both are platform services this module calls.
- Client tenders for other businesses. Those live in `complianceservices` (section 13), which mirrors much of this module.

**Shared code it relies on**

- `businessreadiness`: the pure evaluator that judges requirements against evidence. Both this module and `complianceservices` use it, so the rules are identical.
- `tenderpricing`: the pure price build-up calculator, also shared.
- `shared.TenderDateAlertRules`: the date-alert days, also shared.

## 2. Status and what has not been proven

The Java in patches 0222 to 0243 was written without Maven. Nothing was compiled, no migration was run, and no screen was opened in a browser. What was run: pure rule classes (scratch-compiled with `javac`), frontend unit tests, eslint and `tsc`. Frontend lint shows only six `any` errors in `TenderDetailPage.tsx` and six in `ClientTenderDetailPage.tsx` that were there before; `tsc` shows only two known errors in `fuel/TanksTab.tsx`.

Before relying on the module:

1. Apply patches 0222 to 0243 in order and run `mvn test` and `HandyFlowApplicationTests`.
2. Check that migrations V1024 to V1028 do not clash with newer ones.
3. Run `mvn dependency:tree -Dincludes=org.apache.pdfbox,com.itextpdf` and confirm the PDFBox 3 version and licence.
4. Open one generated cover letter, company profile and tender summary and compare them with an iText-era copy. They were rewritten as HTML and nobody has looked at them.
5. Send one real approval email on a test tenant.

## 3. How a tender moves

| From | To |
|---|---|
| DRAFT | IN_PREPARATION, WITHDRAWN |
| IN_PREPARATION | INTERNAL_REVIEW, WITHDRAWN |
| INTERNAL_REVIEW | READY_TO_SUBMIT, IN_PREPARATION, WITHDRAWN |
| READY_TO_SUBMIT | SUBMITTED, WITHDRAWN |
| SUBMITTED | CLARIFICATION, SHORTLISTED, UNSUCCESSFUL |
| CLARIFICATION | SHORTLISTED, UNSUCCESSFUL |
| SHORTLISTED | NEGOTIATION, AWARDED, UNSUCCESSFUL |
| NEGOTIATION | AWARDED, UNSUCCESSFUL |

AWARDED, UNSUCCESSFUL and WITHDRAWN are closed. DRAFT to READY_TO_SUBMIT are "preparing" statuses: details, requirements, personnel, pricing and packages can change only then. From SUBMITTED onward the tender is locked and key personnel cannot be added or removed (the server refuses with the error code `TENDER_LOCKED`).

The outcome (awarded value, reason) is recorded with `POST /tenders/{id}/outcome`, separately from the status move.

A tender number comes from `TenantNumberingFacade` (prefix TND). It never changes.

## 4. Requirements and readiness

Each tender holds requirement lines: description, source (COMPLIANCE, PROJECTS, HR, FLEET, ACCOUNTING, MANUAL), optionally a link to one of the company's tracked requirements, and a status: MET, MISSING, NOT_APPLICABLE or PENDING_REVIEW. A line is **open** while MISSING or PENDING_REVIEW.

Each line also carries two flags (patch 0236, decision 2):

- **mandatory** (default true): must be settled before the package passes validation and before submission.
- **disqualifying** (default false): the bid is ineligible if it is not met. Independent of mandatory.

Making a line less strict (mandatory off, or disqualifying off) needs a written reason of at least 10 characters. Tightening needs none. Every change is audited with the reason (`TENDER_REQUIREMENT_FLAGS_CHANGED`).

**Readiness** (`GET /tenders/{id}/readiness`) is read-only. For linked requirements it checks the company's registrations and verified documents (type matches, verified, still valid on the closing date) and reports where evidence disagrees with the person's own tick. It never changes a status. A requirement is judged against the tracked-requirement **version** it was linked to; a newer version is reported, not silently applied. A high readiness score never replaces an approval or a settled requirement.

## 5. Key personnel

Employees are referenced from HR by id; external people (sub-contractors, specialists) are entered with type, name and organisation. Roles come from the `PERSONNEL_ROLES` lookup. Personnel are frozen from SUBMITTED onward. The summary PDF and the snapshot read the name and employee number at the time they are produced.

## 6. Pricing

Pricing is on only when the tender "requires pricing" (V317). Editable while the tender is preparing; locked from SUBMITTED. Structure: sections, each with lines (item reference, description, unit, quantity, unit cost). Settings: overhead %, contingency %, profit % and VAT.

```
direct cost   = sum of quantity x unit cost
overhead      = direct cost x overhead %
contingency   = direct cost x contingency %
profit        = (direct cost + overhead + contingency) x profit %
price ex VAT  = direct cost + overhead + contingency + profit
VAT           = price ex VAT x VAT rate (zero when VAT does not apply)
price incl.   = price ex VAT + VAT
```

Profit is a markup in the settings; margin is reported as profit / price ex VAT.

**Rates library** (`/rates`): the company's own cost rates, identified by description + unit + supplier (case and spacing ignored). CSV import updates in place rather than duplicating; a dry run reports what would change and changes nothing.

**Access.** Pricing is commercially sensitive. The summary PDF includes pricing only when the caller asks for it and holds the right to see it, and that copy carries an internal-use warning. A package may include the pricing section only for a caller allowed to see pricing.

## 7. Submission package

The package builder (ADR-005) assembles what is handed to the authority.

**Section types (six in V1)**

| Order | Key | Title | Source |
|---|---|---|---|
| 10 | COVER_LETTER | Cover letter | text, drawn by the platform |
| 20 | COMPANY_PROFILE | Company profile | text, drawn |
| 30 | COMPLIANCE | Compliance response | text, drawn |
| 40 | KEY_PERSONNEL | Key personnel | text, drawn |
| 50 | PRICING | Pricing schedule | built from pricing (restricted) |
| 60 | SUPPORTING_DOCUMENTS | Supporting documents | the company's verified documents |

The plan this was built from uses seven section numbers; see section 15.

**How a build works**

1. The person chooses sections and their order, writes the text sections and picks documents. `POST /tenders/{id}/package/suggested-documents` proposes, for each requirement proved by a document, the verified document valid on the closing date (the longest-valid wins, then the newest).
2. A **preview** plans and validates without building.
3. The **plan** reports what the package would hold. A section that cannot be produced is reported, never dropped silently. A draft may be built without it; a package is only `submissionReady` when nothing chosen is missing and, if the tender requires pricing, pricing is in.
4. The **validator** checks files against the effective submission profile: allowed extensions, maximum file size, total size, file count, ZIP allowed, file name length. A file the profile does not allow is a blocking issue naming the file.
5. **Merge** (`PdfPackageMerger`, Apache PDFBox 3): PDFs and images become one combined PDF. Word, Excel and other originals are kept as they are (in a ZIP where the profile allows). Options: page numbers and compression. Page sizes, rotations and metadata are preserved; the producer is stamped "HandyFlow".
6. **Store** the result with a **manifest**: one entry per file in order plus a SHA-256 hash over the entries (section, name, size and content hash, no timestamps). The same content in the same order always gives the same hash. Each build is a new, immutable version.

**Merge safeguards.** An encrypted PDF needing a password to open is refused. An owner-protected PDF is accepted only if assembling is permitted. Defaults: 100 MB per file, 2 000 pages per file, 5 000 pages per package, 100 million pixels per image. A malformed or unsupported file is refused by name. The caller can raise or lower the limits.

**Submission profiles** layer three levels: global, tenant, then a per-tender override. A system ceiling then lowers any limit to an operational maximum (memory), and says so when it does. A limit nobody stated is bounded by the ceiling too. Profiles are managed at `/submission-profiles`.

**Concurrency.** Package builds on one tender take turns (the tender row is locked). Building and draft saving need the manage permission.

**Draft.** What a person has typed on the package screen is saved per tender, so a reload or colleague does not start over.

**Storage.** Through the platform `FileStorageService` port (`file-storage.provider`). Packages are kept apart from Evidence, which refuses files over 20 MB. The default database backend keeps bytes in a BYTEA column; for real package sizes set the provider to `local` or an object store. The port takes whole byte arrays, so package size is also a memory limit.

**Upload checks.** Uploaded files are checked to be what their extension says (file signature check, patch 0232).

**Text sections** (`TextSectionRenderer`) are drawn as designed A4 pages: letterhead (logo, company, contact lines), a thin running header from page 2, and a footer with company, tender and section plus the page number. The cover letter is laid out as a letter (date, "The Bid Committee", authority, a "Re:" line, closing date). The company profile turns "Label: value" lines into a facts table and "## " lines into headings. A person's text is escaped and never changed or added to. A missing or non-PNG/JPEG logo, or one over 2 MB or 16 million pixels, is dropped and the company name shown alone. They are written as HTML and printed with OpenHTMLtoPDF on PDFBox (patch 0240).

## 8. Approvals (decision 3, patch 0238)

Three steps, each by a different holder of a specific permission:

| Stage | Role | Permission | Covers |
|---|---|---|---|
| PRICING | Commercial Manager | `COMPLIANCE_PRICING_APPROVE` | the price schedule (skipped when the tender needs no price) |
| TECHNICAL_REVIEW | Independent Reviewer | `COMPLIANCE_TECHNICAL_REVIEW` | tender details, requirement responses, key personnel |
| FINAL_PACKAGE | Authorised Final Approver | `COMPLIANCE_PACKAGE_APPROVE` | the built package: its file (SHA-256), everything it was built from, and the pricing and technical approvals it rests on |

**Rules**

- The person who prepared the work cannot approve it (pricing: creator or last editor of the pricing header or lines; technical: tender creator or updater and the package creator; final: the package creator). Rejecting needs the role and a reason of 10 or more characters, not independence.
- An approval stores a **fingerprint** of what it covers. It counts only while the current fingerprint matches. When the work changes, the approval is marked INVALIDATED with a reason and an audit entry; the next look at approvals, a decision, or the gate does this. Rows are never edited except to invalidate or supersede, so the table is the history.
- Final approval needs a ready, current package plus approved technical (and pricing, where required).
- Approval blockers at the gate cannot be overridden. A high readiness score cannot stand in for them.
- The approval switch (`tenders.approvals_required`) defaults to TRUE for new tenders and FALSE for tenders that existed before V1026. A company admin changes it (`PUT /approvals/required`, audited).
- Submission keeps the approved package id, its SHA-256 and the approval ids in the audit entry for the move to SUBMITTED.

Endpoints: `GET /tenders/{id}/approvals`, `POST /{stage}/approve`, `POST /{stage}/reject`, `PUT /required`.

## 9. The submission gate

Moving READY_TO_SUBMIT to SUBMITTED is checked on the server (`SubmissionGateRules`, `TenderSubmissionGate`), never by the screen.

| Kind | What | Can be overridden? |
|---|---|---|
| Blocker | a disqualifying requirement not met; a mandatory requirement Missing or unreviewed; an approval stage not given, rejected or invalidated | No |
| Overridable | no package built; newest package is a draft; newest package out of date | Yes, with a written reason of 10 or more characters, kept in the snapshot and audit trail |
| Note | an optional requirement still open | Shown only |

Blockers return HTTP 409 with `SUBMISSION_BLOCKED` in the message opening "This tender cannot be submitted". Overridable findings open with "This tender is not ready to submit". The tender page reads these openings to choose between "settle this first" and "submit anyway with a reason".

## 10. After submission: snapshot and record

**Snapshot** (`tender_submission_snapshots`): captured automatically when the tender reaches SUBMITTED. It freezes the tender details, requirements with their flags, personnel, pricing, readiness assessment, the company details and the package files, and any override reason. It is not rebuilt later.

**Submission record** (`tender_submissions`, V1024): how and where the bid was handed in (method, reference), made only after the tender is SUBMITTED. It references the newest package by id and hash and does not copy it. `POST /tenders/{id}/submissions`, `POST /tender-submissions/{id}/receipt` (file upload), `POST /tender-submissions/{id}/fail`, `GET /tender-submissions/{id}/receipt`. Only a receipt file moves a record to RECEIPT_CONFIRMED; a typed confirmation number alone is not evidence.

## 11. Preference points (patch 0230, screen 0233)

`POST /preference-points`. The 80/20 system applies up to and including R50 million (VAT included); 90/10 above that. Below R30 000 the preference system does not apply. Price points = P x (1 - (Pt - Pmin) / Pmin), never below zero. Preference points come from the B-BBEE status level (1 to 8), or are supplied directly when an organ of state scores specific goals. Results round to two decimals, half up.

**Not verified against the gazette.** The thresholds are stated assumptions; the tender document always wins.

## 12. Alerts, audit trail and permissions

**Nightly jobs**

- 07:00 `ComplianceExpiryScheduler`: registrations expiring within 30 days or expired, and compliance deadlines due. One cross-tenant sweep, grouped by tenant.
- 07:15 `TenderDateAlertScheduler`: closing 7, 3, 1 and 0 days before and once the day after if still not submitted; briefing and site inspection 3, 1 and 0 days before. One message per company per night, to the company's admins. It stores nothing, so a warning is raised only on those exact days. In a multi-instance deployment use a scheduler lock (Quartz JDBC) to avoid duplicates.

**Audit trail** (`AuditTrailFacade`; action at most 60 characters): `TENDER_CREATED`, `TENDER_DETAILS_CHANGED`, `TENDER_STATUS_CHANGED`, `TENDER_OUTCOME_RECORDED`, `TENDER_REQUIREMENT_ADDED/REMOVED/REWORDED/STATUS_CHANGED/FLAGS_CHANGED`, `TENDER_PERSONNEL_ADDED/REMOVED`, `TENDER_PRICING_SETTINGS_CHANGED`, `TENDER_PRICE_LINE_ADDED/CHANGED/REMOVED`, `TENDER_SUBMISSION_RECORDED`, `TENDER_RECEIPT_CONFIRMED`, `TENDER_SUBMISSION_FAILED`, `TENDER_APPROVAL_GIVEN/REJECTED/INVALIDATED`, `TENDER_APPROVALS_REQUIRED_CHANGED`, and the document events `COMPLIANCE_DOCUMENT_UPLOADED/VERIFIED/DELETED`.

**Permissions** (every new permission needs catalogue rows, metadata and an ADMIN grant; `AuthorityCatalogueCoverageTest` enforces it)

| Permission | Grants |
|---|---|
| `COMPLIANCE_READ` | read everything in the module |
| `COMPLIANCE_MANAGE` | create and change tenders, requirements, personnel, pricing, packages, submissions, registrations, documents, deadlines, lookups, rates |
| `COMPLIANCE_ADMIN` | delete registrations, documents, deadlines; switch approvals on or off |
| `COMPLIANCE_PRICING_APPROVE` | give or reject the pricing approval (financial, second person required) |
| `COMPLIANCE_TECHNICAL_REVIEW` | give or reject the technical review (sensitive, second person required) |
| `COMPLIANCE_PACKAGE_APPROVE` | give or reject the final package approval (sensitive, second person required) |

Every controller first checks the module is on for the tenant (`featureGuard.requireModule("compliancetender")`).

## 13. The client-side twin (`complianceservices`)

A compliance practice prepares tenders for its clients. `complianceservices` carries `ClientTender*` entities that mirror tender, requirement, personnel, pricing and snapshot (decision 1: kept parallel, not merged). Shared pure modules limit drift. Differences:

- **No package builder.** Client tenders have no package, so the gate has no overridable package findings.
- **Flags** (patch 0242): same mandatory and disqualifying flags, same reason rule. Unlike before, an open mandatory line cannot be overridden on this side either.
- **Client approval** (patch 0239): before a client tender is submitted, the client's **authorised representative** must approve it in the client portal. An authorised representative is a portal user with an active grant for that client who the practice has named (`PUT /api/v1/compliance-services/clients/{clientId}/portal-users/{grantId}/authorised-representative`, admin only, audited). Approval is tied to a fingerprint of the tender (details, requirements, personnel, pricing); any change ends it. It can be approved while INTERNAL_REVIEW or READY_TO_SUBMIT. The block at submission cannot be overridden. Existing client tenders have approval switched off (V1027) so in-flight work is not blocked.
- **Notice** (patch 0243): when a client tender moves to INTERNAL_REVIEW or READY_TO_SUBMIT and approval is still owed, each active authorised representative gets one email naming the tender number and name only.
- **Portal.** `GET /api/v1/compliance-services/portal/me/tenders`, `POST .../{tenderId}/approve` and `POST .../{tenderId}/reject`; the portal home shows a Tenders section.

## 14. Data model

| Table | Entity | Notes |
|---|---|---|
| `compliance_registrations` | ComplianceRegistration | company registrations with expiry |
| `compliance_documents` | ComplianceDocument | uploaded, verified documents with validity |
| `compliance_deadlines` | ComplianceDeadline | due dates, mark-done |
| `compliance_requirements` | ComplianceRequirement | tracked requirements; versioned (`new-version`) |
| `tenders` | Tender | `requires_pricing`, `approvals_required`, status, outcome; optimistic `version` |
| `tender_requirements` | TenderRequirement | status plus `mandatory`, `disqualifying` |
| `tender_personnel` | TenderPersonnel | employee reference or external person |
| `tender_pricing`, `tender_pricing_lines` | TenderPricing, TenderPricingLine | settings and lines |
| `tender_rates` | TenderRate | the rates library |
| `tender_lookup_values` | TenderLookupValue | lists: DOCUMENT_TYPES, DEADLINE_TYPES, TENDER_AUTHORITIES, INDUSTRIES, APPLIES_TO, CLASS_OF_WORK, PERSONNEL_ROLES, UNITS |
| `tender_packages`, `tender_package_files` | TenderPackage, TenderPackageFile | immutable versions, manifest, file hash, inputs fingerprint |
| `tender_package_drafts` | TenderPackageDraft | the saved package screen |
| `tender_submission_profiles` | TenderSubmissionProfile | per-tenant limits |
| `tender_submission_snapshots` | TenderSubmissionSnapshot | frozen submission |
| `tender_submissions` | TenderSubmission | submission record and receipt |
| `tender_approvals` | TenderApproval | approval history; never edited except to invalidate or supersede |

**Migrations:** V288 phase 1, V289 tenders, V290 personnel, V291 snapshots, V312 requirement evidence rules, V313 pricing, V314 packages, V315 submission profiles, V316 package file hash, V317 requires pricing, V318 package inputs, V319 external personnel, V320 package drafts, V321 lookup values, V322 rates, V323 client tender pricing, V1024 submissions, V1025 requirement flags, V1026 approvals, V1027 client tender approval, V1028 client requirement flags.

## 15. Known gaps and open decisions

- **Six versus seven section types.** The code has six. The approved first slice names sections 1, 2, 4, 6 and 7, with 3 and 5 deferred. Section 7 has nothing to map to. Nothing is renumbered. Needed: the title of plan section 7 and the numbering document (not in the repo).
- **Six approval questions unanswered:** a dedicated "assigned Pricing Officer" field; whether the technical-review independence check is enough; whether a one-director firm may hold two of the three roles; what the final-package step approves on client tenders; whether naming a portal user is enough for "authorised representative"; whether more than one may be named.
- **No second internal approval chain on client tenders** (pricing, technical, final). Decision 3 does not call for it.
- **No reminder** if a client does not decide, and no notice to the practice when the client decides.
- **iText is still in the pom** for about 24 files in other modules. This module no longer uses it; the AGPL exposure here is closed, not platform-wide.
- **No virus scanner** on uploads.
- **Preference-point thresholds** unverified against the gazette.
- **The snapshot does not freeze** catalogue or rule versions.
- **Stale approvals are marked on the next look**, not at the moment of the change.
- **Package size is a memory limit** with the default database file storage.

## 16. Patch history (0222 to 0243)

Earlier patches (package build safety, personnel lock, snapshot contents, submission record V1024, audit of critical actions) are listed in `git log` from `a8976893`. From 0229 on, each has a note in the audit file.

| Patch | What |
|---|---|
| 0229 | critical actions written to the audit trail |
| 0230 | 80/20 and 90/10 preference point calculator |
| 0231 | nightly closing, briefing and site inspection alerts |
| 0232 | file signature checks on uploads |
| 0233 | preference points screen |
| 0234 | client side: file checks and date alerts, shared rules |
| 0235 | client side: submission gate, personnel lock, audit |
| 0236 | mandatory and disqualifying requirements (decision 2) |
| 0237 | package merging on Apache PDFBox 3 (decision 4) |
| 0238 | pricing, technical and final package approvals (decision 3) |
| 0239 | client approval in the portal before a client tender is submitted |
| 0240 | iText removed from the module: text sections and tender summary on OpenHTMLtoPDF/PDFBox |
| 0241 | docs: six-versus-seven section-type note |
| 0242 | client tender mandatory and disqualifying flags |
| 0243 | email to the client's authorised representative |

## 17. Where the code is

- Backend: `platform/src/main/java/za/co/handyflow/platform/compliancetender` (`api`, `application/internal`, `application/internal/submission`, `domain`, `dto`). The module's public entry is `ComplianceFacade`.
- Client twin: `platform/.../complianceservices` (`ClientTender*`, `CompliancePortalTenderController`).
- Shared: `platform/.../businessreadiness`, `platform/.../tenderpricing`, `platform/.../shared/TenderDateAlertRules`.
- Frontend: `handyflow-web/src/pages/compliancetender` (dashboard, tenders, tender detail, package page, pricing page, rates, registrations, documents, deadlines, approvals card, preference points card, submission card) and `pages/complianceservices/ClientTenderDetailPage.tsx`. Routes: `/compliancetender/:section?`, `/compliancetender/tenders/:id`, `.../pricing`, `.../package`.
- Pure rule classes with their own tests: `SubmissionGateRules`, `RequirementFlagRules`, `TenderApprovalRules`, `SubmissionRecordRules`, `PreferencePointRules`, `PackagePlanner`, `PackageValidator`, `PackageManifest`, `PackageNaming`, `DocumentSuggester`, `ClientTenderGateRules`, `ClientRequirementFlagRules`, `ClientTenderApprovalRules` (in the client domain model).
