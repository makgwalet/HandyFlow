# 11 — Architecture

## 1. Module map

```
                    ┌──────────────────────── HandyFlow platform ────────────────────────┐
 Audit firm  ─────► │  auditpractice  (firm workspace, 38 controllers, 89 internal classes)│
 (tenant A)         │        │  allowed: shared, billing                                   │
                    │        ▼                                                              │
                    │  client link · releases · request bridge · confirmation answer page │
                    │        ▲ consent, one-time codes, active + unexpired link each read │
 Business   ─────►  │  auditor        (business side, 11 controllers, 14 internal classes) │
 (tenant B)         │        │  allowed: shared, evidence, controls, internalaudit,         │
                    │        │           audittrail, identity                                │
 Auditor ─────────► │  auditor portal (PORTAL_USER login, read-only, per business)         │
 (portal user)      └──────────────────────────────────────────────────────────────────────┘
 Third party ─────► public confirmation page  /confirm/:token   (no login, one-time token)
```

Facts:

- A **firm is an ordinary HandyFlow tenant** that has the `auditpractice` module and the `AUDITPRACTICE_*` permissions. A **business** is any tenant with `externalaudit`. A tenant can be both (the firm's own business can be audited by another firm), but a firm can never link to itself (database rule).
- `auditpractice` is declared with `@ApplicationModule(allowedDependencies = {"shared","billing","billing::*"})`. It cannot call the documents scanner, the evidence module, notifications, accounting or internal audit. What it needs it takes from `shared`: `FileStorageService`, `FileSignatureRules`, `EmailService`, `SchedulerLease`.
- `auditor` depends on `evidence`, `controls`, `internalaudit`, `audittrail`, `identity` and `shared`. It does **not** depend on `billing`, so it cannot call `FeatureGuard`; its endpoints are protected by permissions and by the grant instead.
- `internalaudit` does not depend on `auditor`. When Internal Audit shares a finding with an engagement (0647) it checks `external_audit_engagements` by table name through `JdbcTemplate`, so module rules are unchanged.

## 2. Layering inside each module

| Layer | Package | Rule |
|---|---|---|
| API | `…/api` | One controller per area. Reads the tenant from `TenantContext`, calls `featureGuard.requireModule("auditpractice")` (firm side), declares `@PreAuthorize`. No SQL, no business rules. |
| Application | `…/application/internal` | `*Service` classes use `JdbcTemplate` (firm side) or JPA repositories (business side). Each service pairs with a pure `*Rules` class. |
| Rules | `*Rules` | Pure Java, no Spring, no database. Holds every decision that can be unit tested: status moves, validation, windows, wording prompts. |
| Domain (business side) | `…/domain/model`, `…/domain/repository` | JPA entities: `AuditorAccessGrant`, `AuditShare`, `AuditQuery`, `AuditQueryMessage`, `EvidenceRequest`, `EvidenceRequestRound`, `EvidenceRequestComment`, `ExternalAuditEngagement`. |
| DTO | `…/dto` | Narrow response shapes. `SharedFindingResponse` deliberately leaves out owner, creator and source exception. |

The firm side chose `JdbcTemplate` with literal SQL so that tenant scoping is visible in every statement and can be tested by text scan.

## 3. Request flow (firm side)

1. Browser sends the login token. The security filter sets `TenantContext` (tenant id, user id) and authorities.
2. Controller `@PreAuthorize` checks the authority (`AUDITPRACTICE_READ`, `_MANAGE` or `_ADMIN`).
3. `featureGuard.requireModule("auditpractice")` refuses a tenant that does not have the module. Enforcement is switchable platform-wide; when off, the log prints an `ENTITLEMENT-REPORT` line instead of refusing.
4. The service runs SQL that always contains `tenant_id = ?` with the value from `TenantContext`, never from the request body.
5. Where the engagement id comes from the path, the service first proves the engagement belongs to the firm.
6. History rows and access log rows are written in the same call or in their own transaction (the access log uses its own so a failure never breaks reading).

## 4. Services that cross tenants on purpose

These are the only classes outside the tenant-scope scan. Each has a reason, and each limits every statement some other way.

| Service | Why it crosses tenants | What keeps it safe |
|---|---|---|
| `BusinessLinkService` | A business enters a code from a firm and the lookup crosses firms | Code stored only as a fingerprint; every other statement limited to the business's own tenant; 10 wrong codes per tenant per hour refused (`CodeAttemptGuard`, HTTP 429) |
| `BusinessInviteService` | A business starts the link to its firm (0619) | Same as above |
| `BusinessReleaseService` | The business reads what a firm released | Reads only releases for the business's own tenant under an active, unexpired link that allows documents |
| `ConfirmationPublicService` | A third party answers by token without login | SHA-256 of the token; one answer per link; every failure gives the same message; opening the page changes nothing |
| `AlertService` | The daily sweep reads every firm | Emails only that firm's own roles about that firm's own engagements; enabled only by `auditpractice.alerts.enabled=true`; under `SchedulerLease` |
| `FirmRequestBridgeService` (in `auditor`) | Firm request list to the business's evidence requests | Needs `AUDITPRACTICE_*` authority and an active link with `requests_allowed` |

## 5. Scheduled and background work

| Job | Schedule | Default | Notes |
|---|---|---|---|
| Alert sweep (`AlertService`) | Daily 07:30 Africa/Johannesburg | **Off** (`auditpractice.alerts.enabled=false`) | One platform instance runs it (`SchedulerLease`). Weekly repeat per item. Failure for one firm is logged and does not stop the rest. |
| Wrong-code attempt clean-up | On each recorded failure | On | Rows older than one day are deleted |

Nothing else runs in the background. There is no automatic archiving, deletion or retention enforcement.

## 6. Front end

- Routing: `/external-audit/:section?`, `/auditor-practice/:section?` (with redirects from the older `/audit-practice` and from firm sections that once lived under External Audit), `/auditor/portal/*`, `/confirm/:token`.
- Menus come from `navigation/moduleSections.ts`: External Audit sections Overview, Auditors & audit firm, From your auditors, Shared with auditors, Requests & queries, Audit pack, Engagements; Auditor Practice sections Engagements, Clients, Methodology, Quality, Inspection summary, Firm profile. Permission gates per section use `AUDITPRACTICE_READ`.
- Logic lives in `auditPractice.logic.ts` (wording, ratios, byline, sizes). Pages are plain React with TanStack Query; tests mock `apiClient`.
- The firm's engagement page is a long page of panels (one `Engagement*.tsx` file per area). Panels that change data hide their actions when the engagement is completed.

## 7. Design decisions worth knowing

| Decision | Reason |
|---|---|
| Two modules, not one | V1214 merged them and put firm screens in front of businesses and the reverse. V1237 split them again. |
| Own permissions for External Audit | F3: it used Internal Audit's `AUDIT_MANAGE`/`AUDIT_ADMIN`. V1202 added `EXTERNAL_AUDIT_*`; both old and new are accepted so nothing broke. |
| Consent first for any cross-tenant read | A link shares nothing by itself; each read re-checks active and unexpired. |
| Append-only history in the database | So an application bug cannot rewrite what happened. |
| Pure `*Rules` classes | Testable in the build workspace without Spring. |
| Literal SQL in each call | The scope test reads source text; a variable would hide a missing `tenant_id`. |
| Unique bean names (`auditPracticeXxx…`) | Bean names are global; duplicates stopped start-up twice (0595, 0603). |
| No AI | Owner decision ("pause on AI"). |
