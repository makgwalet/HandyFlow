# External Auditor — current state (read-only audit, 2026-12-09)

> **Historical document.** Written on 2026-12-09 before the firm side and most business-side fixes. Its "What does not exist" list and findings F1 to F7 are out of date (F1 to F4 were fixed by 0573 to 0576). For the present state read 10-README-DOCUMENT-INDEX.md and 22-KNOWN-LIMITS-AND-RISKS.md.

Scope: `platform/.../auditor`, its migrations, tests and front end. Nothing was changed. "Not checked" means I did not read it, not that it is fine.

## What exists

The module is the **audited business's side** of an external audit. A business (a tenant) invites an auditor by email; the auditor gets a portal login and sees only what the business shares. There is **no audit firm** in the model: an auditor is a shared `PortalUser` plus one or more access grants, one per business.

| Area | What is there |
|---|---|
| Invitations | `auditor_access_grants` (V241, V407, V412): invite token (32 random bytes, 7 days), grant expiry (default 90 days, max 366), scope note, revoke, re-date, status PENDING / ACTIVE / REVOKED |
| Auth | `/api/v1/auditor/portal/auth/register` (via invite token) and `/login`; portal JWT; authority `PORTAL_USER` |
| Engagements | `external_audit_engagements` (V412): name, firm name (free text), period, entities in scope, status PLANNED / ACTIVE / COMPLETED / ARCHIVED. Access works only while ACTIVE. Manifest endpoint |
| Sharing | `audit_shares` (V407): evidence, control exceptions and findings reach an auditor only after someone shares the item, with a reason; withdraw keeps history. One live share per item |
| Evidence requests | `audit_evidence_requests` + rounds + comments (V413): auditor or business raises a request, business answers in rounds, auditor approves or sends back. Reference `ER-0001` per business. Files are the shared evidence module's |
| Queries | `audit_queries` (V414): auditor raises, business answers, follow-up, resolve, withdraw |
| Internal Audit link | Auditor reads findings with `externalVisibility = SHARED` through a narrower response (no owner, creator or source exception) |
| Audit trail | Every portal view and request/query action is recorded through `AuditTrailFacade` |
| Dashboard | Engagement dashboard builder (business side) |
| Front end | Business side: one section (`AuditorAccessSection`) shown by `ExternalAuditPage`. Auditor side: login, accept invite, home, per-business detail |
| Tests | 81 `@Test` across 9 classes: grant rules, share and expiry, request and query state, portal isolation (13), dashboard, engagement |

Size: about 2,500 lines of Java, about 475 lines of portal TypeScript.

## What does not exist (against the target plan)

No firm, office, staff or methodology; no client acceptance or independence; no firm-side engagement team; no planning, risk, materiality or audit programme; no workpapers, sampling, testing or review notes; no trial balance, GL or analytics; no misstatements, management letters or reports; no quality management; no group audit; no client-portal roles beyond "the business's staff"; no MFA or per-firm billing for auditors.

## Findings in what exists

| # | Finding | Evidence | Severity |
|---|---|---|---|
| F1 | **An auditor who already has a portal account cannot accept a second invite.** Registration refuses with `ACCOUNT_EXISTS` ("log in instead"), and nothing attaches the new grant to the existing user. An auditor with two clients, or a portal user from another portal using the same email, is locked out of the second invite | `AuditorPortalAuthService.registerViaInvite`; `acceptInvite` is called only there | High (blocks the core multi-client use) |
| F2 | **Shares are per business, not per engagement or auditor.** Evidence, exceptions and findings an auditor sees are every live share of the business. Two engagements, or two firms, for the same business see the same shared items. Grants without an engagement see everything shared | `AuditorPortalDataService.sharedIds`, `findSharedForTenant`; `audit_shares` has no engagement column | High for multi-engagement or multi-firm; none today if one auditor per business |
| F3 | **External-audit authority is mixed with Internal Audit permissions.** Business-side evidence-request, query, share and dashboard endpoints require `AUDIT_MANAGE` / `AUDIT_ADMIN`, which are Internal Audit's. Anyone given Internal Audit management can run the external audit side, and the reverse. The share endpoint uses `AUDIT_ADMIN` while Internal Audit has its own `AUDIT_EXTERNAL_SHARE`. Every engagement action (create, start, complete, archive, manifest) uses the single `EXTERNAL_AUDIT_INVITE` | the `@PreAuthorize` lines in `api/` | High (matches your note) |
| F4 | Reference numbers use `MAX + 1` per business. The unique constraint stops duplicates, but two requests at once give one an unhelpful conflict instead of a retry | `EvidenceRequestRepository.highestNumber` | Low |
| F5 | `firm_name` is free text on an engagement. The same firm cannot be recognised across businesses | V412 | Design limit |
| F6 | Auditor logins use the shared `PortalUser` table keyed by email across every portal type | `PortalUser`, `findByEmail` | Medium (related to F1) |
| F7 | Tests are unit tests of rules and services. I found no MockMvc or repository tests that call the endpoints as a user of another tenant | test folder listing | Medium |

## Not checked (needs a read before building on it)

- Evidence storage in the `evidence` module: hashing, versioning, deletion rules, malware scanning, download expiry.
- Login and registration rate limits, MFA, token lifetime and refresh for portal users.
- Whether the business-side section handles every engagement and share action the API offers.
- Notifications and scheduled jobs for overdue requests.
- PDF and manifest generation.
- Module entitlement and `FeatureGuard` use for the auditor endpoints.
- Architecture (Modulith) tests.
