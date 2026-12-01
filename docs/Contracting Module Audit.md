# Contracting Module Audit

Nov 18, 2026 · @Thabang

## Verdict

The assessment is mostly right, but it is out of date in three places. The module has already had a security pass (IAM Phase 0.2, V136, V137): the dev OTP endpoint is off by default, signing-token lookup is by SHA-256 hash, and OTP codes and rate limits are database-backed. The two real P0 problems left are **unsanitised HTML rendered on the public signing page** and **raw signing tokens still stored in the database**. The permission model is also too broad: any holder of `USER_UPDATE` can create, send and sign contracts.

The legal and document gaps in the assessment are confirmed: "ECTA compliant" is printed in every PDF footer, the executed copy is stamped "HandyFlow Tenant" with no VAT number, HR supplies 5 variables, and templates can only be listed and created.

**How far this audit went.** I read the key files and checked each claim in the assessment by search and targeted reading. The module is about 5,750 lines of Java; I did not read every line. Items marked Unverified need a deeper read or a running system. Nothing was compiled or run.

**Recommended order:** (1) sanitise HTML and stop storing raw tokens, (2) split contracting permissions, (3) remove the "ECTA compliant" wording and fix the executed-copy header, (4) add tests for tenant isolation and public signing, (5) only then start on features.

## Assessment claims checked against the code

| Claim in the assessment | Status | Evidence |
| --- | --- | --- |
| Dev OTP endpoint exposes OTPs | Partial (mostly fixed) | `api/OtpDevController.java`: `@ConditionalOnProperty(handyflow.dev.otp-endpoint.enabled, matchIfMissing=false)`, unauthenticated `GET /api/v1/dev/otp/{partyId}`. Off by default. Raw OTP still held in memory in `OtpService.rawStore`; not confirmed whether it is filled when the flag is off. |
| Raw signing tokens persisted | Security issue | `ContractSigningToken.token` (column length 512). V136 made `token_hash` NOT NULL and dropped `contract_parties.signing_token`, but kept `token` to rebuild links (`ContractingService` \~line 934). Auth lookup is by hash (`SigningTokenService` line 145). |
| HTML preview uses dangerouslySetInnerHTML | Security issue | `ContractsTab.tsx:541`, `TemplatesTab.tsx:83` and `:358`, `SigningPage.tsx:451` (public page). No DOMPurify or sanitiser in the web contracting folder. No sanitiser in the contracting Java. |
| Broad USER\_READ / USER\_UPDATE authorities | Security issue | `ContractingController`: reads use `USER_READ` or `USER_UPDATE`; create, send, sign, comment use `USER_UPDATE` or `CONTRACTS_MANAGE`; terminate uses `USER_UPDATE` or `CONTRACTS_ADMIN`. |
| Public signing abuse controls | Partial | OTP rate limit is DB-backed (`OtpRateLimit`, `ContractingService.checkOtpRateLimit`), 3 per 10 minutes per the controller comment. No limit found on the other `/api/v1/sign/{token}` endpoints (contract view, submit, decline, comment). Unverified. |
| Tenant isolation tests | Missing | Tables carry `tenant_id` (V21) and repositories take tenant (`findForUpdate`, `findByTenantAndId`), but the only contracting test is `ContractRecordsTest` (175 lines). |
| PDF footer says "ECTA compliant" | Confirmed | `ContractPdfGenerator.java:468`: " · ECTA compliant · Page " |
| "Page X" not "Page X of Y"; Helvetica | Confirmed | Comment at line 40 admits it; Helvetica fonts at lines 63 to 76. |
| HR supplies 5 of 16 variables | Confirmed (5) | `ContractingHrEventHandler`: `employee_name`, `employee_id_number`, `job_title`, `start_date`, `basic_salary`. The "16" comes from the assessment, not checked here. |
| Dashboard fetches up to 200 contracts | Confirmed | `ContractsDashboard.tsx:33`: `/api/v1/contracts?size=200` |
| Summary does N+1 queries | Confirmed | `ContractingService.getContracts` (lines 176 to 191): per contract `partyRepo.findByContract` and `commentRepo.findUnresolvedAmendments`. |
| Template controller only has create and list | Confirmed | `ContractingController` lines 31 and 39: `GET` and `POST /templates`. No edit, version, archive or delete. |
| Executed copy uses "HandyFlow Tenant" and null VAT | Confirmed | `ContractRecordsService.storeExecutedCopy`: `pdf.generate(c, sigs, "HandyFlow Tenant", null)` |
| Templates omit force majeure, definitions, domicilium | Partial | Seeder header (lines 21 to 25) lists them as intended. A search found force majeure only in that comment, and Domicilium only in the Acknowledgment of Debt template (line 673). Definitions not checked per template. |

## Security findings

| # | Severity | Finding | Where | Fix direction |
| --- | --- | --- | --- | --- |
| S1 | P0 | Stored XSS. Template and contract bodies are rendered as raw HTML, including on the public page external signers open. A staff user who can edit a template could run script in a signer's browser. | `SigningPage.tsx:451`, `ContractsTab.tsx:541`, `TemplatesTab.tsx:83, 358` | Sanitise on the server when saving and again on render (allow-list of tags). Add tests with script payloads. |
| S2 | P0 | Raw signing token stored in the database next to its hash. A database leak gives working signing links. | `ContractSigningToken.token`, `ContractingService` \~line 934 | Show the link once when issued; store only the hash. Reissue instead of re-reading. Needs a product decision on "resend link". |
| S3 | P1 | Authority model too broad. `USER_UPDATE` alone lets a user create, send, sign and comment on any contract. | `ContractingController` `@PreAuthorize` lines 32 to 202 | Contracting-only authorities (read, draft, send, sign on behalf, terminate, template admin). Drop the `USER_*` fallbacks after a migration of existing role grants. |
| S4 | P1 | Public signing endpoints other than OTP have no confirmed rate limit. | `PublicSigningController` | Per-IP and per-token limits; uniform error for bad tokens. |
| S5 | P1 | Dev OTP endpoint is safe by default, but if switched on it returns any OTP without login. | `OtpDevController` | Fail startup if enabled with a production profile. |
| S6 | P2 | Module guard comes only from the path-prefix interceptor (`ModuleEntitlementPaths`: `/api/v1/contracts/`). Contracting controllers sit on the grandfather list `controllers-without-module-guard.txt`. Whether the list endpoint without a trailing slash is covered is unverified. | `ModuleEntitlementPaths.java:30`, `platform/src/test/resources/security/` | Add an endpoint-level test of module entitlement. |
| S7 | Info | Public controllers (`PublicSigningController`, `OtpDevController`) are on `controllers-without-preauthorize.txt`. Expected for public signing; keep it narrow. | same folder | None. |

Already good: tokens are validated by hash, signed with HMAC-SHA256 and checked for revoked and expired state in one shared method (`SigningTokenService`); OTPs are BCrypt-hashed and stored in `OtpVerification`; the contract body and executed copy carry SHA-256 hashes.

## What exists

| Area | Status | Evidence |
| --- | --- | --- |
| Lifecycle: draft, review, send for signing, sign, decline, terminate | Complete (unverified at runtime) | `ContractingController` endpoints; `ContractingService` (1,125 lines) |
| Parties and sequential signing, comments and amendments | Complete | `ContractParty`, `ContractComment`, `ContractingService.notifyNextParty` |
| OTP signing with IP, time and device capture | Complete | `OtpService`, `ContractSignature`, V137 |
| Signing links | Partial | HMAC-signed, hashed lookup; raw token still stored (S2) |
| PDF with audit page, signature images | Needs upgrade | `ContractPdfGenerator` (477 lines): Helvetica, "Page X", ECTA wording |
| Executed copy storage with SHA-256 | Partial | `ContractRecordsService`; wrong tenant name, no VAT |
| Retention and disposal | Complete | `ContractingRetentionProvider.dispose` removes the stored copy and scrubs signatures but keeps the record and hashes; tracked through `RetentionFacade` |
| Expiry and renewal reminders | Partial | `ContractExpiryScheduler` (174 lines); uses `SchedulerLease`. Auto-renewal behaviour not read. |
| Sharing with external recipients | Complete (unverified) | `ContractSharingController`, `ContractSharingService`, `ContractingShareProvider` |
| Templates | Needs upgrade | 9 seeded SA templates in `ContractTemplateSeeder` (681 lines); list and create only. The endpoint description still says 5. |
| HR to contract | Partial | `ContractingHrEventHandler` with `@ApplicationModuleListener`; 5 variables |
| Legal and Compliance link | Unverified | `ContractingFacade` and `ContractingFacadeImpl` exist; not read |
| Web | Partial | `ContractingPage`, `ContractsTab`, `ContractsDashboard`, `TemplatesTab`, `SigningPage`, `ContractSharingSection`; no web tests |
| Migrations | Complete | About 15 contract migrations, V21 to V581, including V136, V137, V138, V434, V581 |
| Tests | Missing | One file: `ContractRecordsTest`. No OTP, signing-token, tenant-isolation, XSS or PDF tests found under the contracting paths. |

## Gaps against the target

The assessment's target features. None of these exist in the module today unless marked.

| Target feature | Status | Note |
| --- | --- | --- |
| Contract document studio (structured editing, clause insertion) | Missing | Bodies are one HTML string edited in `TemplatesTab` and `ContractsTab`. |
| Versioned templates and clause library | Missing | No version, archive or edit endpoint; `ContractTemplate` has no clause model. |
| SA legal rules engine (ECTA, POPIA, BCEA, CPA, NCA, Companies Act) | Missing | Only static wording in templates and the s13 note in the PDF. Rules should be data with effective dates, not code. |
| Negotiation and redlining | Partial | Comments and amendments with an unresolved count exist. No tracked changes or version compare. |
| Obligations tracking | Missing | Expiry reminders only. |
| Renewals | Partial | `autoRenew`-style fields and scheduler exist; workflow not verified. |
| Risk scoring | Missing |  |
| Reporting | Partial | Dashboard exists but reads 200 contracts and counts in the browser. |
| Full HR variable set | Partial | 5 variables from HR. |
| Better PDF (fonts, "Page X of Y", branding, tenant details) | Needs upgrade | `ContractPdfGenerator`. |

**Legal caveat.** The software cannot make a contract enforceable. South African legal practitioners must approve template wording, rules and signing methods, and the system must not label anything "compliant" without recorded evidence.

## Proposed build phases, reuse and decisions

**Phases (nothing started; each needs your go-ahead)**

1. **Security hardening.** Sanitise HTML (S1), stop storing raw tokens (S2), split authorities (S3), rate limits (S4), production guard on the dev endpoint (S5). Add tests for XSS, public signing, tenant isolation and module entitlement.
2. **Correctness and wording.** Remove "ECTA compliant", real tenant name and VAT on the executed copy, "Page X of Y", embedded font, fix N+1 and a server-side dashboard summary.
3. **Templates.** Edit, version, archive, publish; seed missing clauses (definitions, force majeure, domicilium) for lawyer review.
4. **Variables.** Full HR variable set and a variable registry per template.
5. **Obligations, renewals, reporting.**
6. **Legal rules and risk engine**, versioned, with lawyer sign-off recorded.

**Reuse, no new engines:** `DocumentStore` for files, `RetentionFacade` for disposal, `SchedulerLease` for jobs, Modulith events for HR, the Legal/Compliance `ContractingFacade`, and the existing security-list tests.

**Decisions needed**

- Resending a signing link: is it acceptable to issue a new link each time (needed to stop storing raw tokens)?
- New authority names for contracting, and how existing roles are migrated.
- Who is the South African legal reviewer for template wording?
- Are signing methods beyond OTP (advanced electronic signature) in scope?
- Should the full implementation prompt from the assessment be drafted next, or start Phase 1 directly?
