# Creative: architecture

For developers. Written from the code on 2 December 2026.

## 1. Where it lives

| Part | Location |
|---|---|
| Backend module | `platform/src/main/java/za/co/handyflow/platform/creative` |
| Migrations | `platform/src/main/resources/db/migration` (V35 to V1043, see [Data model](CREATIVE-DATA-MODEL.md)) |
| Frontend pages | `handyflow-web/src/pages/creative/` |
| Menu | `CREATIVE_SECTIONS` in `handyflow-web/src/navigation/moduleSections.ts` |
| Routes | `/creative/:section?` (staff); public `/creative/approve/:token`, `/creative/delivery/:token`, `/creative/portal/:token` in `App.tsx` |
| Tests | `platform/src/test/java/.../creative` (36 classes) |
| Docs | `docs/creative` |

## 2. Layers

```
api/                 controllers: authorise, call FeatureGuard, call one service, wrap in ApiResponse
application/internal services (transactions, audit, orchestration) and pure *Rules classes (no Spring)
domain/model         JPA entities (UUID id, embedded TenantId, @Version, Instant timestamps)
domain/repository    Spring Data repositories (every method takes the tenant)
dto/                 request and response records
```

Conventions that hold across the module:

- **Entities**: UUID `id`, `@Embedded TenantId` mapped to `tenant_id`, protected no-argument constructor, Lombok `@Getter`, `@Version`, static `create(...)` factories, state changes through methods.
- **Rules are pure.** `CreJobStatusRules`, `CreCostingRules`, `CreProfitRules`, `CreFreelancerRules`, `CreRetainerRules`, `CrePlanRules`, `CreScopeRules`, `CreDeliveryRules`, `CrePortalRules`, `CreCapacityRules`, `CreTemplateRules`, `CreAssetRules`, `CreBriefRules`, `CreEnquiryRules`, `CreCertificateRules` and `CreativeFileRules` take values and return values, so they are tested without a database.
- **Services own the transaction**, load by tenant, call the rules, save, audit.
- **Errors** are `HandyFlowException(message, HttpStatus, errorCode)` or `ResourceNotFoundException`.
- **Controllers** carry `@PreAuthorize` (tested by `ControllerAccessCoverageTest`) and call `FeatureGuard.requireModule("creative")` on each method (except the original controller, listed in `controllers-without-module-guard.txt`).

## 3. Module boundaries (Spring Modulith)

`package-info.java`:

```java
@ApplicationModule(allowedDependencies = {"shared", "approvals", "approvals::*", "audittrail", "audittrail::*", "invoicing", "invoicing::*", "crm", "billing"})
```

| Dependency | Used for | Entry point |
|---|---|---|
| shared | file storage, tenant context, exceptions, rate limiter, mail, tokens | `FileStorageService`, `TenantContext`, `RateLimiter` |
| approvals | proof approval | `ApprovalFacade.submitAdHoc`, `actOnPublicStep` |
| audittrail | audit | `AuditTrailFacade.record(tenantId, action, itemType, itemId, before, after)` |
| invoicing | quotes and invoices | `InvoicingFacade.createDraftQuote`, `findQuoteStatus`, `invoiceQuote`, `findQuoteBilling`, `createDraftInvoice` |
| crm | customer lookup | customer facade |
| billing | VAT settings | billing facade |

Creative must not depend on `hr`, `tasks`, `projects` or `contracting`. A new dependency means editing this declaration and the module test.

## 4. Files

All files go through `shared.FileStorageService` under `creative/{tenant}/{job}/proofs|deliverables|thumbnails`, `creative/{tenant}/assets/{asset}`, and the freelancer document path. Rows keep `storage_key`, `checksum`, `file_size`.

- Provider is chosen by `file-storage.provider`. The default stores bytes in the database; `local` writes to disk. No object-store provider exists yet. Because Creative holds large files, moving to an object store is the main scale task ([Limits](CREATIVE-LIMITS-AND-ROADMAP.md)).
- `CreativeFileRules` decides what is accepted, from the name and the opening bytes. The sender's content type is ignored.
- If a database save fails after a file was stored, the file is removed again.
- Older proofs and deliverables may still hold base64 in `file_url`; reading them still works. No migration job moves them.

## 5. Public (token) access

Client approval, delivery and client page use secret tokens under `/api/v1/creative/approve/...`, which is already open in the security configuration, so no security rule was added.

- Tokens: 256 random bits from `SecureRandom`, 64 hex characters, unique. Unknown or wrongly sized token returns a plain 404 without a database call where the size is wrong.
- The service resolves the token to a record, then fetches everything **through that record's job and tenant**. Ids in the path are never trusted alone.
- Rate limit: 120 per minute per client address for delivery and portal (`RateLimiter`, key `creative:delivery:{ip}`).
- Proof approval uses the approvals engine's own step tokens and rules.

## 6. Approval flow

1. `CreativeService.sendProofToClient` calls `approvalFacade.submitAdHoc(...)`, stores `approvalRequest.id` on the proof (`linkApprovalRequest`).
2. The engine emails each approver (single, sequential or parallel) and tracks steps.
3. A client decision arrives at `/approve/{token}/approve|reject`, which calls `approvalFacade.actOnPublicStep(token, action, comment, ip)`.
4. Creative updates the proof and job status from the engine's result. (Known gap: this path does not use `CreJobStatusRules`.)
5. The certificate reads the engine's record and re-hashes the stored file.

## 7. Scheduled work

`CreativeNotificationScheduler`: 08:00 overdue-job alerts and 09:00 unapproved-proof reminders, both `Africa/Johannesburg`, idempotent through `overdue_alert_sent_at` and `reminder_sent_at`. The reminder delay is `creative.reminder.unapproved-hours` (default 48). Whether `@EnableScheduling` backs them is assumed from other modules' use, not re-verified here.

## 8. Extension points, including AI

Decision (2 December): **no AI assistance now**, and no client data may be sent to an AI provider. The structure that keeps a controlled integration possible later:

| Need | Where it would attach | Guard rails to build with it |
|---|---|---|
| Brief drafting or summarising | Behind `CreativeBriefService` through a new port interface in `shared` (for example `CreativeAssistant`) with a "none" default implementation, switched by a property exactly like `file-storage.provider` | Off by default; per-company switch; the person sees and approves any suggestion before it is saved; nothing is sent without the company's explicit setting |
| Proof feedback summaries | A read-only service over `cre_proof_comments` | Staff-only; no client-identifying data leaves the platform unless configured; every call audited with what was sent |
| Task suggestions from a brief | Behind `CreativePlanService` | Suggestions only, never auto-saved |
| Cost narrative | Behind the report services | Aggregates only, no names |
| Every AI call | One audit event `CREATIVE_AI_*`, rate limit, size cap, redaction | Needs a data-protection decision first |

Nothing in this table exists. It records where it would go so it is added in one place rather than spread through services.

Other extension points: new report groupings (extend `CreProfitRules.group`), new job types (`CREATIVE_BAD_JOB_TYPE` list), new file types (`CreativeFileRules`), a new payment or accounting link (a new facade method in Invoicing, not a new dependency).

## 9. Frontend

- `CreativePage.tsx` is a sectioned page (`SectionedModulePage`) plus a large job modal with tabs. Panels per feature are separate files: `CreativeEnquiriesPanel`, `CreativePlanPanel`, `CreativeCostingPanel` (with `CreativeFreelancerPanel`), `CreativeScopePanel`, `CreativeAssetsPanel`, `CreativeDeliveryPanel`, `CreativePortalPanel`, `CreativeRetainersPanel`, `CreativeReportsPanel`, `CreativeOverviewPanel`, `CreativeWorkloadPanel`, `CreativeTemplateBar`, `CreativeBriefForm`.
- Public pages: `CreativeApprovePage`, `CreativeDeliveryPage`, `CreativePortalPage`.
- Menu items are hidden by permission (`permission` field in `CREATIVE_SECTIONS`). Buttons inside a job are **not** hidden by permission yet; the server refuses.
- Data fetching uses TanStack Query with `apiClient`.

## 10. How to add a feature

1. Migration (next free number; check clashes). 2. Entity and repository (tenant on every method). 3. A pure rules class with a unit test. 4. Service (transaction, rules, audit). 5. Controller method with `@PreAuthorize` using the right authorities (add to `CreativeAuthorityMatrixTest` expectations if it is produce or client work) and `FeatureGuard`. 6. Permission rows if new (INSERT with all metadata columns). 7. DTOs. 8. Frontend panel. 9. Update these docs: regenerate the endpoint, permission and table pages.

## 11. Decisions on record

| Decision | Choice |
|---|---|
| Own plan model or Tasks | Creative owns a small plan model |
| Own quote or catalogue | No: Invoicing and Catalogue |
| Client access | Secret links, no accounts; client page read-only unless switched on |
| Freelancers | Cost records on a job; no login |
| Starting roles | Three editable copies, applied once, not system roles |
| Permissions | MANAGE kept as umbrella; PRODUCE, CLIENT, FINANCE added |
| AI | Deferred; hook point reserved |
