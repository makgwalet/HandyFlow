# HandyFlow Creative module: current-state audit and phased plan

1 Dec 2026. Branch `claude/compliance-tender-audit`, commit after `2d8c1e3c`.

This is the audit the Creative plan asks for before any building. It is based on reading the code. Nothing was compiled or run, and no screen was opened. Where a statement is an inference rather than something read, it says so.

## 1. Summary

Creative today is a **small proofing-and-approval tool**, not the agency platform in the plan. It has about 2 650 lines of Java, one 1 340-line React page and one public approval page. It does one thing reasonably well: a job holds numbered proof versions, a client approves them from an emailed link (through the shared approvals engine, single, sequential or parallel), and comments can be pinned on an image or stamped on a video timecode.

Almost everything else in the plan is missing: no service catalogue, enquiries, structured briefs, proposals, quotation, project phases or tasks, resources, scope changes, retainers, time, costing, profitability or client portal.

Four things need attention before building on it:

1. **A cross-tenant hole** in proof handling. Fixed in patch 0245 (section 4).
2. **Files are stored as base64 text inside PostgreSQL** (`cre_proofs.file_url`, `thumbnail_url`, `cre_deliverables.file_url`), which the plan rules out and which will not scale.
3. **Job status can be set to anything from anywhere.** "Approve" and "Deliver" need no approved proof; "Cancel" works after "Invoiced".
4. **The module cannot talk to Invoicing, CRM, Projects or Contracting.** Its Spring Modulith declaration allows only `shared` and `approvals`, and `cre_jobs.invoice_id` is never set by anything.

## 2. What exists (evidence)

**Backend** (`platform/.../creative`): `api/CreativeController.java` (19 endpoints), `application/internal/CreativeService.java` (1 123 lines), `CreativeNotificationScheduler.java`, `CreativePdfGenerator.java`, four entities and four repositories, 19 DTOs. `package-info.java`: `@ApplicationModule(allowedDependencies = {"shared", "approvals", "approvals::*"})`.

**Endpoints** (`/api/v1/creative`): `GET /summary`; jobs list, get, create, update, soft-delete, `POST /jobs/{id}/action/{START|SEND|REVISE|APPROVE|DELIVER|CANCEL}`; proofs list, upload, file download, configure approvers, send, team comment; deliverables list and add. Public, no login, under `/approve/{token}`: view, approve, reject, comment.

**Data** (migrations V35, V139 to V142, V247): `cre_jobs`, `cre_proofs`, `cre_proof_comments` (author TEAM or CLIENT, `anchor_x/y`, `timecode_seconds`), `cre_proof_approvers` (now only pre-send staging), `cre_deliverables`. `cre_proofs.approval_request_id` links to the shared approvals engine.

**Screens**: `pages/creative/CreativePage.tsx` (job list plus a job modal with tabs Details, Brief, Proofs, Deliverables; create-job modal; version compare modal; image and video preview with pins) and `CreativeApprovePage.tsx` (public client page). The route `/creative/:section?` accepts a section but the page does not use sections.

**Permissions**: two only, `CREATIVE_READ` and `CREATIVE_MANAGE` (V35, metadata in V590).

**Entitlement**: `ModuleEntitlementPaths` maps `/api/v1/creative/` to module `creative`, so the path filter enforces the subscription. The controller is on the `controllers-without-module-guard.txt` exemption list. There are no limits (users, storage, active jobs) and no usage metering.

**Notifications**: daily 08:00 and 09:00 (Johannesburg) jobs for unapproved-proof reminders and overdue jobs, idempotent through `reminder_sent_at` and `overdue_alert_sent_at`.

**Tests**: one test class, `CreativeServiceEscapingTest` (HTML escaping in email templates). Patch 0245 adds `CreativeServiceProofOwnershipTest`.

## 3. Capability matrix against the plan

| Capability | Backend | Frontend | Database | Permissions | Tests | Status | Gap |
|---|---|---|---|---|---|---|---|
| Creative business configuration | none | none | none | none | none | MISSING | operating model, terminology, departments |
| Service catalogue | none | none | none | none | none | MISSING | would reference Catalogue, not duplicate it |
| Clients | `customer_id` free UUID plus copied `client_name`, `client_email` | text fields | no FK, no check that the customer exists | none | none | PARTIAL | not tied to CRM; copies drift |
| Enquiries | none | none | none | none | none | MISSING | |
| Creative briefs | one free-text `brief` column | Brief tab (text) | `cre_jobs.brief` | READ/MANAGE | none | PARTIAL | no structure, templates, versions, completeness, approval |
| Proposals and scope | none (`budget`, `quoted_amount` numbers only) | none | none | none | none | MISSING | |
| Quotation via Invoicing | none | none | `invoice_id` never written | none | none | MISSING | module may not depend on invoicing |
| Project engine (phases, tasks, milestones) | none; a job is one flat record | none | none | none | none | MISSING | Tasks supports `CREATIVE_JOB` links; Creative does not use it |
| Workflow engine | fixed status string, no rules | action buttons | `status` text | none | none | PARTIAL / BROKEN | any action from any state |
| Production (photo, video, design, branding) | `job_type` label only | none | none | none | none | MISSING | video timecode comments exist |
| Resources and capacity | single `assigned_to` | none | FK to users | none | none | MISSING | |
| Asset management | proofs and deliverables only | list, preview | base64 TEXT in Postgres | none | none | PARTIAL | no library, tags, folders, search, metadata, storage port |
| Asset versioning | `version_number` per job proof, newest supersedes pending | compare modal | no unique key on (job, version) | none | none | PARTIAL | immutability not enforced; entity has mutators |
| Proofing and feedback | pins (x,y), timecode, TEAM/CLIENT | works | yes | MANAGE | none | PARTIAL | no page number, no internal-only comments, no consolidated feedback |
| Client approval (version-specific) | via shared approvals engine; approver IP kept | public page | `approval_request_id` | token | none | PARTIAL | approval lock of the version, approving person identity beyond name/email/IP, evidence document are not tied together |
| Certificate of approval | `CreativePdfGenerator` (OpenPDF) | none | none | none | none | UNKNOWN | no caller found by name search; probably dead code |
| Revisions | status `IN_REVISION` | button | none | none | none | PARTIAL | no rounds, allowance, deadline or charge |
| Scope change control | none | none | none | none | none | MISSING | |
| Delivery | deliverable upload plus email to client | list, add | base64 TEXT | MANAGE | none | PARTIAL | no packaging, no secure client download found, no handover check |
| Client portal | single-proof token page | one page | none | none | none | PARTIAL | not a portal: no projects list, files, messages, billing |
| Time tracking | none | none | none | none | none | MISSING | |
| Budget, costs, profitability | `budget`, `quoted_amount` columns | shown | numeric | none | none | MISSING | no actuals, no margin |
| Retainers | none | none | none | none | none | MISSING | |
| Dashboards and reports | `/summary` counts | tiles | n/a | READ | none | PARTIAL | counts only |
| Automation | reminders and overdue alerts | n/a | flags | none | none | PARTIAL | |
| Roles and granular permissions | two permissions | n/a | V35, V590 | | none | PARTIAL | plan wants about 30 and role templates |
| Entitlements and limits | path filter | n/a | module key `creative` | | none | PARTIAL | no metering of storage, users, active jobs |
| Audit | none in this module | none | none | none | none | MISSING | other modules call `AuditTrailFacade`; this one does not |
| Tenant isolation tests | | | | | 5 added in 0245 | PARTIAL | |

## 4. Defects found

| # | Severity | Finding | Evidence | Status |
|---|---|---|---|---|
| C1 | **Critical** | **Cross-tenant access to proofs.** `getProofFile`, `addTeamComment`, `configureApprovers` and `sendProofToClient` check that the job in the URL belongs to the caller, then fetch the proof by id alone. A person in tenant A can send their own job id with tenant B's proof id to download B's file, comment on it, change its approvers, or send it to an email address. Proof ids are random UUIDs, so exploitation needs a leaked id, but ids appear in emails and URLs. | `CreativeService` lines around 195, 239, 351, 598 before the fix | **Fixed in patch 0245**, with tests |
| C2 | High | **Files stored as base64 text in PostgreSQL**, and uploaded as base64 inside JSON. No size limit on the DTOs (`@NotBlank` only). Large files bloat the database and the request memory. The platform already has `FileStorageService` (local disk, database, object store) that other modules use. | `UploadProofRequest`, `AddDeliverableRequest`, `V35` columns `TEXT` | Fixed in 0247 for new files; older rows stay readable from the database until migrated |
| C3 | High | **No status rules.** `CreJob.transition` assigns whatever it is given. `DELIVER` works from BRIEFING; `APPROVE` needs no approved proof; `CANCEL` works on an invoiced job; `markInvoiced` has no caller. Uploading a proof moves any job, including a CANCELLED or DELIVERED one, to AWAITING_APPROVAL. | `CreJob.java`, `CreativeService.updateStatus`, `uploadProof` | Partly fixed in 0248: status rules and 409 on invalid moves; `markInvoiced` still waits for the invoicing link (phase 2) |
| C4 | Medium | **Uploader-supplied content type** is stored and later returned with the file. If it is served inline, an uploaded HTML or SVG file could run script in a staff member's browser. Not verified: depends on how the controller writes the response. No signature check of what the file really is (the compliance tender module has one). | `CreativeService.getProofFile` | Fixed in 0247: type comes from the file name, SVG/HTML refused, `nosniff`, older odd names served as download-only |
| C5 | Medium | **Hard-coded production URL** `https://app.handyflow.co.za/creative/approve/{token}` in three email builders. Staging and other deployments send links to production. | `CreativeService` lines around 335, 479, 825 | Fixed in 0248: uses `app.frontend.url`, like the other modules |
| C6 | Medium | **Update ignores null**, so a field cannot be cleared (due date, budget, notes). | `CreJob.updateDetails` | Fixed in 0248: `clearFields` on the update request; omitted fields stay unchanged |
| C7 | Medium | **No audit trail.** Approvals, status changes, deletes and downloads leave no audit event. Approval evidence is limited to the approvals engine's own record and `approved_by_ip`. | no `AuditTrailFacade` use in the module | Fixed in 0248 for staff actions; client approve/reject evidence stays with the approval engine |
| C8 | Low | **Proof version has no unique constraint** on (job, version). `findMaxVersion + 1` under concurrent uploads can duplicate. The job row has `@Version` but the proof insert does not lock it. | `V35`, `uploadProof` | Corrected: the (job, version) unique constraint already existed in V35. 0248 adds a row lock on upload so two uploads queue instead of one failing |
| C9 | Low | **Certificate PDF unused**, so the "approval evidence" the plan wants is not produced. | `CreativePdfGenerator` | Confirmed (no caller) and fixed in 0257: endpoint added, certificate now pins the approved file by checksum |
| C10 | Low | Module cannot call Invoicing, CRM, Tasks, Projects, Contracting or Marketing. | `package-info.java` | Design decision |
| C11 | High | **Staff proof preview is broken.** The frontend calls `GET /jobs/{jobId}/proofs/{proofId}/file`, but `CreativeController` has no such mapping (`getProofFile` existed only in the service). Previews and version comparison return 404. Deliverables had no download endpoint at all. | `CreativeController`, `CreativePage.tsx` | Fixed in 0247 (both endpoints added, Download button on deliverables) |

## 5. Ownership boundaries and what to reuse

The plan says not to duplicate other modules. What already exists on the platform:

- **Invoicing**: `InvoicingFacade.createDraftInvoice(...)` and `findInvoiceStatus(...)`, `findInvoiceSummaries(...)`. A quotation or invoice for Creative work can be made through it. Creative would need `invoicing` added to its allowed dependencies.
- **Files**: `shared.FileStorageService` (provider chosen by `file-storage.provider`). Creative should use it instead of base64 columns.
- **Approvals**: already used. Keep.
- **Tasks**: supports a `CREATIVE_JOB` link type. Task lists for a job can reuse Tasks instead of a new task engine, if Tasks is licensed with Creative (see decision 2).
- **CRM, Contracting, Marketing, Bookings, Events, HR, Evidence, Audit trail**: all exist as modules; none is used by Creative today.

## 6. Decisions needed from you

1. **Own project engine or Tasks/Projects?** The plan recommends Creative owns its lifecycle and reuses shared capabilities where they fit, and says a customer must not need another paid module. That means either a small Creative-owned task and milestone model, or entitling Tasks with Creative. Which?
2. **Which packaging for this release?** The plan's MVP is clients, enquiries, briefs, proposals, projects, versioned assets, basic proofing, revisions, portal, quotation link, basic costing. Approve that list or change it.
3. **Existing data.** Existing proofs hold base64 in the database. Moving them to file storage is a data migration. Confirm it should run in place, and whether any tenants have large data.
4. **Status rules.** The current free-for-all lets "Approve" and "Deliver" be set by hand. Confirm that approval must come from an approved proof (and a manual override, if wanted, needs a reason).
5. **Permissions.** Move from two permissions to the granular set in the plan, keeping `CREATIVE_READ` and `CREATIVE_MANAGE` working as they do, or keep two for now?
6. **Portal.** Keep the emailed-token approach for a single proof, or build the authenticated client portal (invitation, per-client isolation), as `complianceservices` did?

## 7. Phased plan (small patches, each with tests)

Each phase lists what changes before it starts, per the plan's controls. Nothing here is built except patch 0245.

**Phase 0 (this audit, done).** Evidence-based gap report, plus patch 0245 for C1.

**Phase 1: make the foundation safe** (about 5 patches, no new features)
1. Move proof and deliverable files to `FileStorageService`; keep old base64 rows readable; add a size limit and a file signature check; serve with a safe content type and `Content-Disposition`. Migration adds `storage_key`, `checksum`, `file_size`. (C2, C4)
2. Job status rules: a transition table (BRIEFING, IN_PROGRESS, AWAITING_APPROVAL, IN_REVISION, APPROVED, DELIVERED, INVOICED, CANCELLED), proofs only on open jobs, approval set by the approvals engine not by hand. (C3)
3. Audit events on create, update, delete, status change, send, approve, reject, download. (C7)
4. Clear-a-field updates; unique (job, version) with a lock on upload; configurable base URL. (C5, C6, C8)
5. Granular permissions and role templates if decision 5 says so.

**Phase 2: agency foundation** (client link, structured briefs, service catalogue, proposal with deliverables and exclusions, quotation through Invoicing, accept-and-generate-project). Needs decisions 1 and 2.

**Phase 3: production** (project phases, tasks, milestones, assignment, time entries, budgets and actual costs, project templates).

**Phase 4: proofing and delivery** (asset library with immutable versions, revision rounds with allowance, scope-change requests, delivery packages with expiring links, client portal, version-locked approval certificate).

**Phase 5: commercial intelligence** (profitability per project, client and service, retainers, dashboards and the fifteen reports).

**Phase 6: advanced** (freelancers, capacity planning, photography and video production templates, automation, AI features with human review).

## 8. Not verified

- No Maven, no running application, no browser.
- Whether the controller serves proof files with the stored content type (C4).
- Whether `CreativePdfGenerator` has any caller beyond name search (C9).
- The token lifetime now enforced by the approvals engine (the entity still says 72 hours but new sends use the engine).
- How many tenants use Creative and how much base64 data exists.

## 9. Acceptance scenarios from the plan

Of the 25 scenarios, today only these can be said to work in part: 10 (upload a versioned asset), 12 and 13 (client can view and comment on a proof and request changes against it), 15 (a client can approve), 21 to 23 (module entitlement, restricted operations, tenant isolation, subject to the C1 fix and without tests beyond 0245). The rest are not met.

## 10. Phase 1, patch 1 (0247): files out of PostgreSQL

What changed:
- New uploads are decoded on the server, checked, and saved through the platform `FileStorageService` under `creative/{tenant}/{job}/proofs|deliverables|thumbnails`. The row keeps only the storage key, a SHA-256 checksum and the real size. Migration `V1029__creative_file_storage.sql` adds the columns and lets `cre_deliverables.file_url` be empty.
- The request shape is unchanged (base64 in JSON), so the screens that upload need no change.
- `CreativeFileRules` (pure, tested): accepts .png, .jpg, .jpeg, .gif, .webp, .pdf, .mp4, .m4v, .mov, .webm; the opening bytes must match the extension; programs are refused; SVG, HTML and anything else are refused by name; 50 MB per file, 2 MB for a preview image. The content type is worked out from the file name and the sender's value is ignored.
- Staff can now preview a proof (`GET /jobs/{jobId}/proofs/{proofId}/file`) and download a deliverable (`GET /jobs/{jobId}/deliverables/{deliverableId}/file`). Both check the job belongs to the caller's tenant and the file belongs to that job. Responses carry `nosniff` and `no-store`.
- If the database save fails after the file was stored, the file is removed again.

Left as it was, on purpose:
- Older rows still hold base64 in `file_url` and are read from there. Nothing is migrated automatically. A one-off job to move them is a separate, reversible step.
- The client approval page still receives the file as base64 inside the JSON, now read from the file store. Moving it to a streamed, token-checked download is a later change; it needs the public page edited too.
- No virus scan. No per-tenant storage quota.
- Deleting a job is a soft delete, so its files stay in the store.

## 11. Phase 1, patch 2 (0248): status rules, audit, clearing fields, URL

- `CreJobStatusRules` (pure): START from BRIEFING or IN_REVISION; SEND from IN_PROGRESS; REVISE from AWAITING_APPROVAL or APPROVED; APPROVE from AWAITING_APPROVAL; DELIVER from APPROVED; CANCEL from any live status. DELIVERED, INVOICED and CANCELLED accept no action. An invalid move returns 409 `CREATIVE_INVALID_TRANSITION`. A proof can be uploaded to any live job (not delivered, invoiced or cancelled).
- Audit events through `AuditTrailFacade`: CREATIVE_JOB_CREATED / UPDATED / DELETED / STATUS_CHANGED, CREATIVE_PROOF_UPLOADED / SENT, CREATIVE_DELIVERABLE_ADDED / DOWNLOADED. Proof previews are not logged (too noisy).
- `UpdateJobRequest.clearFields` (optional list: description, brief, dueDate, budget, quotedAmount, assignedTo, notes, clientEmail).
- Approval emails build their link from `app.frontend.url`.
- Not changed: a client approving or rejecting through the emailed link still updates the job without the status rules, so a client can still act on a proof of a cancelled job. That belongs with the approvals rework.

## 12. Phase 2, patch 1 (0249): quote a job through Invoicing

Decision taken on the plan's defaults: Creative does not build its own quote or service catalogue. Invoicing already has quotes (send, client accept or reject, convert to an invoice by percentage for deposits) and the Catalogue module already holds priced items, so a Creative job raises a quote there.

- `InvoicingFacade.createDraftQuote` and `findQuoteStatus` (new). The quote is created as a DRAFT only. Nothing is sent; a person reviews and sends it in Invoicing. VAT is decided by the company's VAT status, not by Creative.
- `POST /api/v1/creative/jobs/{jobId}/quote` (CREATIVE_MANAGE) and `GET .../quote` (CREATIVE_READ). The job needs a linked customer, one quote per job, and not cancelled or invoiced. The job keeps the quote id and number, the quoted amount follows the quote's subtotal, and the quote's promised scope (what is included, what is not, revision rounds included) is stored on the job. Migration `V1030__creative_job_quote.sql`.
- The create-job form now has a customer search, so jobs can be linked to a CRM customer. Without a link the quote button is replaced by a note.
- Module boundaries: Creative's allowed dependencies now include `audittrail` (needed since 0248, which was missing it) and `invoicing`.

Not done yet: raising an invoice (deposit or final) from the accepted quote, and setting the job to INVOICED when that invoice is issued; moving a job forward when the client accepts the quote; structured briefs; the enquiry stage. A job's customer id is not checked against the tenant when the job is created; the quote step checks it, so a foreign id cannot produce a quote.

## 13. Phase 2, patch 2 (0250): invoice from the accepted quote

- `InvoicingFacade.invoiceQuote` and `findQuoteBilling` (new) wrap Invoicing's own quote-to-invoice conversion, including part billing (a deposit, then the rest). Invoicing still decides what can be billed; Creative passes its message on as a 409.
- `POST /api/v1/creative/jobs/{jobId}/invoice` with an optional `percent` (empty means all that is left). The quote must be ACCEPTED by the client in Invoicing. The invoice is a draft; nothing is issued or sent. The job keeps the latest invoice id.
- `GET .../quote` now also returns the billed and remaining percentage.
- A delivered job whose whole quote has been invoiced becomes INVOICED, whether the last invoice or the delivery comes last. This happens when the final invoice is raised, which is a draft, not when it is issued or paid. Reacting to the invoice being issued needs an event from Invoicing and is not built.
- The Quote card on the job shows what share is invoiced and offers "Invoice this % (deposit)" and "Invoice what is left" once the quote is accepted.
- No schema change.

## 14. Phase 2, patch 3 (0251): enquiries and structured briefs

- **Enquiries** (`cre_enquiries`, migration `V1031`): a prospective piece of work before it is a job. States NEW, CONVERTED, LOST. A new enquiry can be edited, turned into a job (the job starts in BRIEFING with the customer, contact and message carried over, and the enquiry keeps the job id) or marked lost with a reason; a lost one can be reopened. Endpoints under `/api/v1/creative/enquiries`. Every move is checked (`CreEnquiryRules`) and audited. A new "Enquiries" section in the Creative menu lists them.
- **Structured brief** (`cre_job_briefs`, one per job): objectives, target audience, key message, tone, deliverables, references, constraints, approver. `GET/PUT /api/v1/creative/jobs/{jobId}/brief`. The brief is saved as a whole (an emptied field is cleared). It is complete when objectives, audience and deliverables are filled; the response says which are missing. This is shown, not enforced: work can start on an incomplete brief. The Brief tab of a job has the form above the old free-text brief, which is kept.
- **New defect found and fixed (C12):** `findJob` returned soft-deleted jobs, so a deleted job could still be read, changed, quoted or have proofs added by its id. It now treats a deleted job as not found. The customer id on a new job is also now checked against the company's customers.
- The new controller calls `FeatureGuard.requireModule("creative")` on every method (the access-coverage test does not allow new controllers on its debt list); Creative's allowed dependencies add `crm` and `billing`.

Not built: enquiry capture from the website or email, enquiry-to-quote in one step, brief templates per job type, and a brief sign-off by the client.

## 15. Phase 3, patch 1 (0252): work plan (milestones and tasks)

Decision taken on the plan's default (decision 1): Creative owns a small plan model, so a customer does not need the Tasks module.

- Tables `cre_milestones` and `cre_tasks` (migration `V1032__creative_work_plan.sql`). A milestone is a stage of the job (OPEN or DONE). A task is TODO, IN_PROGRESS or DONE, with an optional milestone, assignee, due date and estimated hours.
- Rules (`CrePlanRules`, pure): the plan can be changed only while the job is live (not delivered, invoiced or cancelled); a milestone can be completed only when none of its tasks is open; a task cannot be added to a finished milestone, nor reopened inside one until the milestone is reopened; a milestone with tasks cannot be deleted. Progress is done tasks over all tasks.
- API under `/api/v1/creative/jobs/{jobId}`: `GET /plan`, milestones (`POST`, `PUT /{id}`, `POST /{id}/complete`, `POST /{id}/reopen`, `DELETE /{id}`) and tasks (`POST`, `PUT /{id}`, `POST /{id}/status`, `DELETE /{id}`). Every change returns the whole plan. Changes are audited. The controller checks the `creative` module.
- A "Plan" tab on the job shows progress, milestones with their tasks, and a form to add tasks with an assignee from the company's users.

Limits: the assignee's user id is not checked against the company's users (the screen only offers the company's own users); no drag-to-reorder (tasks and milestones keep creation order); no templates, dependencies or reminders; the existing Tasks module and its CREATIVE_JOB link are not used. Time entries and budget against actual cost are the next patch.

## 16. Phase 3, patch 2 (0253): time, costs and margin

- Tables `cre_time_entries` and `cre_job_costs`, plus `cre_jobs.default_hourly_rate` (migration `V1033__creative_time_and_costs.sql`). Time is 0.01 to 24 hours a row, with an optional task, person and hourly cost rate. A cost is a description, an optional supplier, an amount excluding VAT and a date.
- Rate rules: an entry with no rate takes the job's default rate when it is logged. An edit that names no rate keeps the rate the entry already had, so changing the default later does not rewrite old entries. With no rate at all, the hours count but the cost does not, and the screen says so.
- Money rules (`CreCostingRules`, pure, all excluding VAT): revenue is the job's quoted amount; total cost is time cost plus other costs; margin is revenue less total cost; margin percent is of revenue; budget used is total cost over the internal budget. With no quote or no budget the related figures are empty, not zero. Cost exactly on budget is not over budget.
- Time and costs can be changed until the job is cancelled or invoiced; after that the API answers 409 `CREATIVE_COSTING_CLOSED` and the tab is read-only. A task from another job, or another job's entry, is not found.
- API under `/api/v1/creative/jobs/{jobId}/costing`: `GET`, `PUT /rate`, `POST/PUT/DELETE /time[/{id}]`, `POST/PUT/DELETE /costs[/{id}]`. Every method calls `FeatureGuard.requireModule("creative")`. Reading needs CREATIVE_READ; changing needs CREATIVE_MANAGE. Every change is audited.
- A "Costing" tab shows quoted, cost, margin, budget and hours cards, a default-rate control, and forms and lists for time and costs.

Limits: the person and task ids are not checked against the company's users on the server (a task is checked against the job); no timer, no weekly timesheet and no approval of time; no cross-job profitability, per-client or per-service reports (Phase 5); the quote is used as revenue, not what was finally invoiced.

## 17. Phase 4, patch 1 (0254): revision rounds and scope changes

- Tables `cre_revisions` and `cre_scope_changes` (migration `V1034__creative_revisions_and_scope_changes.sql`).
- Revision rounds: every REVISE action on a job writes a numbered round (with an optional reason sent in the request body). The round number is taken inside the insert, and a unique (job, round) constraint stops two requests taking the same number. `GET /jobs/{jobId}/revisions` returns the allowance from the quote, rounds used, rounds left and which rounds are over the allowance. No allowance on the quote means no limit. Going over the allowance is flagged, not blocked.
- Scope changes: extra work with an extra price (excluding VAT) and optional hours, PROPOSED then APPROVED, REJECTED or WITHDRAWN once, with a note and who decided. They can be raised and decided while the job is live (not delivered, invoiced or cancelled); otherwise 409 `CREATIVE_SCOPE_CLOSED`. A decided change answers 409 `CREATIVE_SCOPE_CHANGE_DECIDED` if decided again. Endpoints under `/api/v1/creative/jobs/{jobId}`: `GET/POST /scope-changes`, `POST /scope-changes/{id}/approve|reject|withdraw`, all with the module guard and audited.
- Costing: revenue is now the quote plus approved scope changes (`approvedScopeAmount` is also returned). The Invoicing quote is not changed.
- A "Scope" tab shows revision rounds against the allowance and the scope-change list with "Client agreed", "Declined" and "Withdraw".

Limits: "Client agreed" is recorded by staff; the client cannot approve a scope change in a portal yet. The revision reason can be sent to the API but the "Request revision" button does not ask for one yet. A client rejecting a proof through the emailed link still does not start a revision round (known limit from section 10). Approved scope changes are not added to the quote or invoice automatically, so invoice them through Invoicing.

## 18. Phase 4, patch 2 (0255): asset library with immutable versions

- Tables `cre_assets` and `cre_asset_versions` (migration `V1035__creative_asset_library.sql`). An asset has a name, description, tags, a kind (IMAGE, VIDEO or DOCUMENT, taken from the extension), and an optional job and customer. Each file is a numbered version with its storage key, SHA-256 checksum, size, type and note. Version columns are `updatable = false`, the entity has no way to change them, and (asset, version) is unique, so a changed file is always a new version.
- Files use the same rules as proofs and deliverables (`CreativeFileRules`: extension list, contents checked against the extension, 50 MB limit, programs and SVG/HTML refused) and the same file store, under `creative/{tenant}/assets/{asset}`. If saving the rows fails after the file was stored, the stored file is removed.
- A new version must be the same kind as the asset (409-style 400 `CREATIVE_ASSET_KIND_MISMATCH`). Two uploads at once cannot take the same number: the asset row is locked while the number is chosen.
- API under `/api/v1/creative/assets`: `GET` (search by text, tag, kind, job, customer; the newest 500 assets), `GET/PUT/DELETE /{id}`, `POST` (create with first file), `POST /{id}/versions`, `GET /{id}/versions/{n}/file`. Every method calls the module guard; reading needs CREATIVE_READ, changing needs CREATIVE_MANAGE. Create, update, new version, download and delete are audited. Downloads are served with nosniff and no-store.
- An "Assets" section in Creative lists the library with search and filters, shows version history with download, and adds a new version from a chosen file.

Limits: removing an asset hides it and keeps its stored files; search runs over the newest 500 assets, not the whole library; files are uploaded as base64 in JSON like proofs, so the 50 MB limit is practical rather than comfortable; no previews or thumbnails in the library yet; no folders or collections; no virus scan; tags are free text; linking an asset to a job or customer is in the API but the screen does not offer it yet. Delivery packages with expiring links and the version-locked approval certificate are the next Phase 4 patch.

## 19. Phase 4, patch 3 (0256): delivery packages with expiring client links

- Tables `cre_delivery_packages` and `cre_delivery_items` (migration `V1036__creative_delivery_packages.sql`). A package belongs to a job and holds up to 50 files: the job's deliverables and/or pinned versions of library assets. Each item copies the file's storage key, name, size and checksum when the package is made, and the item has no update path, so the client always gets the file that was chosen. Both sources are themselves never changed.
- The link carries a 64-character token from 256 random bits (`SecureRandom`). It lasts 14 days unless 1 to 90 is chosen. It can be extended (counted from now), withdrawn at once, and reopened after expiry unless withdrawn. A withdrawn link stays withdrawn and cannot be extended.
- Client side, no sign-in: `GET /api/v1/creative/approve/delivery/{token}` and `.../files/{itemId}`. They sit under the existing public `/approve/` path so no security rule was added. An unknown or wrongly sized token is a plain 404; an expired or withdrawn link answers 410 with a clear message. Requests are limited to 120 a minute per client address. Files are served with nosniff and no-store, with the type taken from the file name. Each download is counted and audited.
- Staff side, under `/api/v1/creative/jobs/{jobId}/delivery-packages`: `GET`, `POST`, `POST /{id}/revoke`, `POST /{id}/extend`. The module guard is called on every method; reading needs CREATIVE_READ, changing needs CREATIVE_MANAGE. Creating, sending, extending, withdrawing and downloading are audited. Sending emails the link to the client with the client's text escaped.
- Screens: a "Delivery" tab on the job (pick files, set days, optional client name and email, copy link, extend, withdraw, see downloads) and a public page at `/creative/delivery/:token`.

Limits: a deliverable uploaded before file storage existed (base64 in the database) is refused with a message to upload it again; the client page shows files by name and size with no previews; the link is the only key (anyone holding it can download until it expires), so use short lifetimes for sensitive work; no download password, no per-download notification to the team, no zip of all files, and downloads are counted per file, not per person. The version-locked approval certificate (C9) is the remaining Phase 4 item.

## 20. Phase 4, patch 4 (0257): version-locked approval certificate (C9)

- Confirmed C9: `CreativePdfGenerator.generateApprovalCertificate` had no caller, so no certificate could be downloaded. It also had a defect of the C1 kind: it loaded the proof by id without checking that it belonged to the job and the company, so a proof id from another company could be used with one of your own jobs.
- Fix: the proof must belong to the job and the company, otherwise it is not found. A new endpoint `GET /api/v1/creative/jobs/{jobId}/proofs/{proofId}/certificate` (CREATIVE_READ) returns the PDF, with nosniff and no-store.
- Version-locked: the certificate now names the approved version and file, its size and SHA-256 checksum recorded at upload, and a reference (first 8 characters of the proof id). When the certificate is made, the stored file is read and hashed again. The certificate says VERIFIED, WARNING (does not match), or not available (an older proof with no checksum, or a file that could not be read). A missing checksum is never reported as verified. The check result is recorded in the audit trail with `CREATIVE_CERTIFICATE_ISSUED`.
- A "Download certificate" link appears on an approved proof.

Limits: the certificate is not digitally signed (it says so); it records the person who completed the approval and, for multi-approver proofs, not yet each approver's step; there is no stored copy of the certificate, each download is made fresh from current data; proofs uploaded before checksums existed show "not available".

Phase 4 is now complete apart from the client portal as a single place to see everything (proofs, deliveries, quotes and invoices), which is left for a later patch.

## 21. Phase 5, patch 1 (0258): profitability report

- No new tables. Three aggregate queries (time, other costs, approved scope changes, each summed per job for the company) and one job query (`findForReport`) feed a pure grouping class, `CreProfitRules`.
- `GET /api/v1/creative/reports/profitability?from=&to=&groupBy=CLIENT|TYPE|JOB`, module guard, CREATIVE_MANAGE (margins and rates are sensitive; role templates are still to come). Jobs are those created in the period (whole days in South African time, both ends included), default the last 12 months, at most 5 years; cancelled and deleted jobs are left out. A reversed or over-long range, or an unknown grouping, answers 400.
- Figures, all excluding VAT: revenue is the quote plus approved scope changes (same rule as the Costing tab); cost is rated hours at their rate plus other costs; margin is revenue less cost; margin percent is of revenue and empty when there is none. Hours with no rate add no cost and are shown as their own count so a flattering margin is not hidden. A job with no quote counts its cost but no revenue, is counted as "no quote", and a negative margin is flagged as a loss.
- Grouping by client uses the linked customer when the job has one, otherwise the typed name ignoring case and spaces. Rows are ordered by revenue.
- At most 2,000 jobs are read; the report says so when it hits that.
- A "Reports" section with date range, grouping buttons, totals cards, a table and CSV export (cells starting with a formula character are quoted so a spreadsheet does not run them).

Limits: the period is by job creation date, not by when work was done or invoiced; revenue is the quote and approved extras, not what was invoiced or paid; internal costs use the rate stored on each time entry; no comparison with the previous period, no trend chart, no budget-versus-actual across jobs; the executive dashboard, retainers and per-service (catalogue item) profitability are still to do.

## 22. Phase 5, patch 2 (0259): retainers

- Tables `cre_retainers` and `cre_retainer_periods`, and `cre_jobs.retainer_id` (migration `V1037__creative_retainers.sql`). A retainer belongs to a customer and has a monthly fee, optional included hours, an optional rate for extra hours, a start date and an optional end date. All amounts exclude VAT.
- Jobs are linked to a retainer by hand, and only jobs for the same customer can be linked (409 otherwise); a job can be on one retainer at a time. Hours for a month are the time entries on the retainer's jobs with a work date in that month.
- Billing: `POST /api/v1/creative/retainers/{id}/bill` with a month such as 2026-11. Only a finished month, inside the retainer's term, can be invoiced. It creates a DRAFT invoice in Invoicing (never issued) with the fee line and, when hours exceed the allowance and a rate is set, a second line for the extra hours, with VAT taken from the company's VAT settings for the end of that month. The month is recorded with the figures it was billed on, and a unique key on retainer and month stops a second invoice for the same month (409). The invoice and the record are saved in one transaction.
- Hours over the allowance with no overage rate are shown as "no overage rate set" and are not charged. With no included hours, nothing counts as extra.
- Endpoints under `/api/v1/creative/retainers`: reading needs CREATIVE_READ, changing and billing need CREATIVE_MANAGE; the module guard is called on every method; creating, changing, linking, unlinking and billing are audited.
- Screen: a "Retainers" section with a list showing this month's usage, a detail view with up to 24 months, a "Create draft invoice" button on each finished month, and linking of jobs.

Limits: no proration for a part first or last month (the full fee is billed for every month in the term); no rollover of unused hours; no pause; changes to the fee or hours apply to months not yet invoiced, and invoiced months keep their figures; billing is by month only, and the draft invoice has to be checked and issued in Invoicing; a month's hours count by work date, so time added later to a month that is already invoiced is not billed; the retainer's customer cannot be changed after creation; the executive dashboard and per-service profitability are still to do.

## 23. Phase 5, patch 3 (0260): studio overview

- No new tables. `GET /api/v1/creative/reports/overview` (module guard, CREATIVE_MANAGE because it shows margins) returns one set of figures: jobs in progress (including revisions), jobs waiting on the client and how many of those have not changed for 7 days, overdue jobs, jobs due in the next 7 days, scope changes still to decide, active retainers and their monthly fees, finished retainer months not yet invoiced, and the last 90 days' revenue, cost and margin with up to five loss-making jobs.
- The last-90-days figures reuse the profitability report, so they follow the same rules (quote plus approved scope changes, rated time plus other costs, excluding VAT, 2,000-job cap).
- Months ready to invoice are counted for every retainer, including ended ones, over the last 24 months.
- Screen: an "Overview" section, first in the Creative menu and shown only to people with CREATIVE_MANAGE. The section is hidden by the menu, and the endpoint enforces the same permission.

Limits: "waiting on the client" age is the time since the job last changed, not since the proof was sent; no trend or comparison with the previous period; no per-service (catalogue item) profitability; the default landing section is still Jobs.

## 24. Granular permissions, first step (0261): CREATIVE_FINANCE

- New permission `CREATIVE_FINANCE` (migration `V1038__creative_finance_permission.sql`, with module metadata, sensitive, grantable by an admin). It covers the money side of Creative: the Overview, the profitability report, retainers (view, change, link jobs, invoice), setting a job's hourly rate, and a job's other costs.
- `CREATIVE_MANAGE` still runs jobs, proofs, scope changes, assets, delivery and logging time.
- Nobody loses access on upgrade: every role that holds CREATIVE_MANAGE, and each company's ADMIN role, receives CREATIVE_FINANCE. A company that wants a "producer" who cannot see margins takes CREATIVE_FINANCE off that role.
- The Overview, Retainers and Reports sections in the menu now need CREATIVE_FINANCE; the endpoints enforce the same.

Limits: the Costing tab leak is closed in section 25. No ready-made role templates yet (for example Producer, Finance, Client-service); decision 5 in section 15 is therefore only half done.

## 25. Costing tab without money (0262)

- `GET /jobs/{id}/costing` and the time endpoints now answer according to the caller. With CREATIVE_FINANCE the response is as before. Without it, `moneyHidden` is true and the response keeps hours, dates, people, notes, estimated hours and the count of hours with no rate, and drops the default rate, each entry's rate and cost, other costs, the quote, approved scope amount, budget and margin (`CreCostingRules.withoutMoney`).
- People without CREATIVE_FINANCE can still log, change and delete time. Any rate they send is ignored: a new entry takes the job's default rate and an edited entry keeps the rate it had.
- The Costing tab shows only hours and the time list for those people: no rate field, cost column, other costs or money tiles.

Limits: hours with no rate are still counted for them, which says nothing about money; a user who can read the job itself still sees its budget and quoted amount on the job (the job response, not the Costing tab); that field set is still to be reviewed.

## 26. Phase 6, patch 1 (0263): workload

- No new tables. `GET /api/v1/creative/capacity?weeks=&hoursPerWeek=` (module guard, CREATIVE_READ, no money in it). It reads tasks that are not done on jobs still being worked (not delivered, invoiced, cancelled or deleted), at most 5,000, and the hours each person logged this week.
- Per person, estimated hours are placed in the week the task is due (weeks start on Monday, 1 to 8 weeks from this week, default 4). Tasks due before today are "late", tasks beyond the last week are "later", tasks with no due date are "no date", and tasks with no estimate add no hours and are counted. Tasks nobody is assigned to are their own row, last. A person is "over capacity" when any week has more estimated hours than the hours per week set (default 40, 1 to 168).
- Screen: a "Workload" section with a people-by-weeks table and the percentage of the week used.

Limits: it plans by estimated hours and due date only; a task is counted wholly in its due week rather than spread across the days before it; no leave, public holidays, part-time hours or per-person capacity (one hours-per-week figure applies to everyone); logged time is shown for the current week only; the capacity of freelancers is not separate.

## 27. Phase 6, patch 2 (0264): job templates

- Tables `cre_job_templates` and `cre_template_items` (migration `V1039__creative_job_templates.sql`). A template has a name, an optional job type and description, and up to 100 tasks. Each task has an optional stage, optional estimated hours and an optional number of days after the start date it is due. At most 200 templates per company.
- Applying (`POST /api/v1/creative/templates/{id}/apply`): adds the template's tasks to a job's plan after what is already there. Tasks with a stage go under a milestone of that name, stages in the order they first appear; a stage's due date is the latest due date of its tasks. Due dates are the start date (today when none is given) plus each task's days. Nothing is assigned. A job that is delivered, invoiced or cancelled is refused (409), like any other plan change.
- Saving a job's plan as a template (`POST /templates/from-job/{jobId}`): copies its tasks, stages and estimates, and turns due dates into days counted from the earliest due date. A job with no tasks is refused. The job's type is kept.
- Also: list, open, replace (`PUT`) and delete. Creating, changing, deleting and applying are audited. Reading needs CREATIVE_READ; everything else needs CREATIVE_MANAGE. The module guard is on every method.
- Screen: a bar at the top of a job's Plan tab to pick a template, set a start date and add its tasks, delete a template, or save this plan as a template.

Limits: no screen to edit a template's tasks by hand (the API allows it); templates are not linked to jobs, so changing one does not change jobs that used it; applying twice adds the tasks twice; no default assignees, descriptions or checklists on template tasks; saving a plan does not keep who it was assigned to; a template cannot yet create the job itself (create the job, then apply).

## 28. Client portal (0265)

Decision (user, 2 December): a per-job link, no HandyFlow account. Read-only by default; approving or asking for changes from the page is an option the company switches on.

- Table `cre_job_portals` (migration `V1040__creative_client_portal.sql`). A job has at most one working link (a unique index on the job where the link is not withdrawn). The token is 64 hex characters from 256 random bits (the same generator as delivery links) and is unique.
- Staff, under `/api/v1/creative/jobs/{jobId}/portal`, all CREATIVE_MANAGE (the response holds the secret link) with the module guard on every method: `GET` the working link, `POST` make a new one (a working link is withdrawn first, so regenerating stops the old address at once), `PUT` change "client can approve or ask for changes", "show comment history" and the expiry, `DELETE` withdraw. Length is 1 to 365 days, 30 when not given. Making, changing, withdrawing and regenerating are audited.
- Client, no sign-in, under the existing public `/api/v1/creative/approve/portal/{token}` path, limited to 120 requests a minute per client address: the page, a proof's file, approve, and request changes. An unknown or wrongly sized token is a plain 404; a withdrawn or expired link answers 410 with a message.
- What the client sees: company, a short reference (JOB-XXXXXXXX), title, status, due date, progress percent and milestones (titles, dates, status), revisions included, used and left, proofs with version, status and a View button, active delivery packages with their file names and the existing download page, the quote number, status and total with a link to the existing public quote page (only once the quote was sent), and the invoice number, status and total once it is no longer a draft. The invoice link is not offered, because Invoicing has no public invoice page.
- What the client never sees: internal notes, costs, margins, hourly rates, time entries, tasks, assignees or any staff name. Staff comments appear (only when comment history is on) under the studio's name; client comments appear under the name the client typed.
- Approving or asking for changes reuses the approval engine through the proof's own step link, so the existing rules, notifications, job status changes and certificate all apply. It works only for a proof waiting on exactly one person; with several approvers each person still uses their own emailed link, and the portal says so. It also needs the link to allow actions (otherwise 403) and a typed name to approve or a reason to ask for changes.
- A proof or file is always looked up through the link's own job, so changing an id in the address returns 404 for anything on another job or company.
- Audit trail: the page opened, a proof opened, an approval (with the name typed), a request for changes. A failure to audit is logged and never stops the client seeing their page. Views are also counted on the link.
- Staff screen: a "Client page" tab on the job (create, copy, expiry, switches, new link, withdraw). Public screen: `/creative/portal/:token`.

Limits: a proof's change request through the portal moves the job to revision but, like the emailed link, does not start a numbered revision round; the client cannot write free comments on the page (only approve or ask for changes); proofs with several approvers cannot be decided here; the link is a bearer token, so anyone holding it can open it until it expires or is withdrawn; there is no password on it; there is no invoice payment link; the audit entries list the action and the typed name, not the client's address (the approval engine records that for approvals).

## 29. Freelancer cost tracking (0266)

Decision (user, 2 December): freelancers are job-level external records used for cost tracking. They are not HandyFlow users: no login, no invitation, no permissions.

- Tables `cre_freelancers`, `cre_freelancer_entries` and `cre_freelancer_documents`, and a new column `cre_time_entries.billable` (default true), in `V1041__creative_freelancers.sql`.
- A freelancer belongs to one job and has a name, a skill, an agreed rate that is HOURLY or DAILY, a currency (rand when empty) and notes. A currency other than ZAR needs an exchange rate to rand (also enforced by a database check). Rand is the only currency in the reports.
- An entry is a date, hours (hourly) or days (daily), a description, and a billable flag. At most 24 hours or 1 day an entry. An entry costs nothing until it is approved. Approving fixes the cost at the freelancer's rate and exchange rate on that day, so changing the rate later does not change approved entries. An approved entry can be changed or deleted only after "Reopen", which takes it out of the cost again. Hourly and daily cannot be swapped once a freelancer has entries, and a freelancer with entries cannot be removed.
- Supporting documents (their invoice or timesheet): PDF or image, checked by the same file rules as proofs, 20 per freelancer, kept in the file store. Downloads are audited. Removing a document keeps the stored file.
- Endpoints under `/api/v1/creative/jobs/{jobId}/freelancers` (freelancers, `/entries`, `/entries/{id}/approve`, `/entries/{id}/reopen`, `/documents`). Every method needs CREATIVE_FINANCE and has the module guard. Changes are refused on a cancelled or invoiced job. Adding, changing, removing, logging, approving, reopening and documents are all audited.
- The job's cost now has four parts. Costing shows staff cost (time at its rate), freelancer cost (approved entries), other costs, and the total of the three. Margin and budget use the total. The Costing summary also splits logged staff hours into billable and not billable (the new checkbox on a time entry; not billable still costs). The profitability report and the overview use the same cost, and the report has an "Of which freelancers" column. Example: revenue 25,000 less staff 4,000, freelancers 5,000 and other 2,000 gives a margin of 14,000 (tested).
- People without CREATIVE_FINANCE never see freelancer cost: the figure is empty in the costing response and the freelancer section is not shown.

Limits: only finance can log or approve freelancer work (no producer access yet, because it shows rates); no separate approver from the person who logs the work; freelancer entries are not tied to a task; billable is a flag for reporting, it does not change what is quoted or invoiced; billable and non-billable are counted in hours or days, not value; exchange rates are typed by hand; documents are PDF or images only (no Word or Excel); one freelancer is one job, so someone working on several jobs is added to each; per-freelancer reports across jobs are not built.

## 30. Starting roles (0267)

Decision (user, 2 December): three editable starting roles for every company, kept apart from the system's permission definitions. They are starting configurations, not system roles.

- Migration `V1042__role_templates.sql` adds `role_templates` and `role_template_permissions` (the definitions: key, role name, description, permission names) and `tenant_role_template_seeds` (which company has been offered which template, the role created, and whether it was `CREATED` or `NAME_TAKEN`). The `permissions` table is not touched. Permission names in a template that do not exist in a database are left out of the copy.
- The three templates: PRODUCER (CREATIVE_READ, CREATIVE_MANAGE, CUSTOMER_READ), FINANCE (CREATIVE_READ, CREATIVE_FINANCE, INVOICE_READ, CUSTOMER_READ, REPORT_VIEW), CLIENT-SERVICE (CREATIVE_READ, CREATIVE_MANAGE, CUSTOMER_READ). Role names are kept in capitals like every other role.
- The migration gives every existing company its three roles as ordinary rows in `roles` and `role_permissions`. A company that already has a role of that name keeps it exactly as it is (recorded as `NAME_TAKEN`). The migration writes no `user_roles` rows, so nobody is given any of them. New companies get the three roles when they register (`RoleService.seedStartingRoles`, called after the ADMIN role is created); the owner still holds ADMIN only.
- A template is applied at most once per company. If a company renames or deletes a starting role, later deployments do not put it back, and a later change to a template changes no existing role.
- Renaming, cloning and deleting did not exist, so they were added for every role (`RoleAdminService`, `UserController`, all ROLE_MANAGE): `PUT /api/v1/identity/roles/{id}` (name and description), `POST /roles/{id}/clone` (a copy of the permissions under a new name, "X COPY" when none is given, held by nobody), `DELETE /roles/{id}`. Editing permissions already existed. The ADMIN role cannot be renamed or deleted and "ADMIN" cannot be used as a name. A clone needs the caller to hold every permission being copied, as creating a role does. A role held by any user, or named by any invitation (invitations are kept as a record), cannot be deleted. All three are audited in the access log.
- The Roles screen has Rename, Clone and Delete next to Edit permissions for every role except ADMIN.
- Enforcement is in the backend: the roles carry the existing authorities, and every Creative endpoint already checks CREATIVE_READ, CREATIVE_MANAGE or CREATIVE_FINANCE.

Limits: Creative has only three permissions, so PRODUCER and CLIENT-SERVICE start with the same Creative access (the descriptions differ, the permissions do not); telling them apart needs finer Creative permissions, for example one for plan and deliveries and one for briefs and client messages, which is a decision for you. A starting role that a company deleted cannot be brought back from a screen (the company creates a new role, or clones one). A role that was ever named by an invitation cannot be deleted. The Roles screen does not mark which roles started as templates. Renaming does not sign anyone out. Companies that already had a role called PRODUCER, FINANCE or CLIENT-SERVICE get no starting role of that name.

## 31. Producer and client-service made different (0268)

Decision (user, 2 December): fix the sameness noted in section 30.

- Migration `V1043__creative_produce_and_client_permissions.sql` adds `CREATIVE_PRODUCE` (running a job) and `CREATIVE_CLIENT` (client-facing work), with module and sensitivity metadata, and gives both to each company's ADMIN role.
- `CREATIVE_MANAGE` still opens everything it did, so no existing role loses access and no existing role is given the new ones. A test reads every Creative controller's `@PreAuthorize` and fails if a produce or client method does not also accept `CREATIVE_MANAGE`.
- Production only: create, change, move and delete jobs; upload a proof; add a deliverable; plan, milestones and tasks; deliveries; assets; templates.
- Client only: create, change, lose and reopen enquiries; save a brief.
- Either: convert an enquiry; set proof approvers and send a proof; team comments on a proof; scope changes and revisions; the client page link; logging time.
- Money: quote and invoice from a job also open to `CREATIVE_FINANCE`, because the finance role is meant to handle quotes and invoice references. Reading everything still needs `CREATIVE_READ`.
- Starting roles: PRODUCER is now CREATIVE_READ, CREATIVE_PRODUCE, CUSTOMER_READ and CLIENT-SERVICE is CREATIVE_READ, CREATIVE_CLIENT, CUSTOMER_READ. Companies registered later get these. Roles seeded by V1042 are moved over only when they are still exactly as seeded and nobody holds them or has been invited to them; any role a company changed is left alone, and a role already in use keeps CREATIVE_MANAGE.

Limits: the screens still show every button to anyone who can read, so a producer who clicks an enquiry button gets a refusal from the server rather than a hidden button; this is a gap to close next. Which methods fall on which side is my reading of the descriptions (for example, quotes and invoices are with finance, the plan is with production) and is easy to move: change the annotation and the test. A person who needs both kinds of work holds both permissions.
