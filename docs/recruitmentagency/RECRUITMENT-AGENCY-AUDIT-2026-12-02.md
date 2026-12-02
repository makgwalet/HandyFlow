# Recruitment Agency module: audit of the current code (Phase 0)

Date: 2 December 2026. Scope: `platform/.../recruitmentagency`, its Flyway migrations (V221, V222, V223, V230, V238, V590 rows), the frontend pages and API clients, and how it is guarded.

**How this was done:** by reading the source. Nothing was compiled, run or clicked, and no database was inspected. Every finding names the file it came from. A finding marked *not verified* is something I could not confirm from the code alone.

## 1. What exists today

| Area | What is there |
|---|---|
| Backend | 9 entities, 9 repositories, 3 controllers (agency, portal auth, portal data), 1 service of 746 lines, 1 portal data service, 1 guarantee scheduler, 24 DTOs. About 3,000 lines in total |
| Database | `reca_agency_profiles`, `reca_agency_clients`, `reca_requisitions`, `reca_candidates`, `reca_placements`, `reca_placement_stage_history`, invoices, payments, portal access grants |
| Frontend | One 1,017-line page (`RecruitmentAgencyPage.tsx`) with two sections, Clients & Requisitions and Candidate Pool. Client tabs: Requisitions, Invoices, Portal Access. Four small client-portal pages |
| Permissions | Three: `RECRUITMENTAGENCY_READ`, `_MANAGE`, `_ADMIN` (V230), plus `USER_*` on many endpoints (see F1) |
| Tests | **None.** The only references under `src/test` are two security allow-list files |
| Module key | `recruitmentagency` (in `FeatureGuard.requireModule`, permission metadata). The plan wants `RECRUITMENT_AGENCY` |

The internal **Recruiter** module next door is much richer (about 8,200 lines, 40 test classes, requisitions, screening, talent pool, verification, offers, consent, retention, diversity, audit, approvals). It serves one employer, and `recruitmentagency` is not allowed to depend on it (`package-info.java` lists the allowed modules). Its rule classes are a good model to copy from, not import.

## 2. The most important structural gap

The plan's central rule is that **candidate, application, submission and placement are separate records**. Today there is one record, `RecAgencyPlacement`, created with stage `SUBMITTED`. It stands in for application, submission, interview, offer and placement at once. There are no applications, screening, interviews, offers, consent records, agreements, price books or guarantee claims. Everything in the plan beyond client, requisition, candidate, placement, invoice and portal login is new build.

## 3. Findings (historical risks checked against the code)

| # | Severity | Finding | Evidence |
|---|---|---|---|
| F1 | **P0** | **Mixed authorities.** 13 of the 32 endpoints use generic `USER_*` permissions instead of recruitment ones: candidate search, CV upload and download, submit candidate, list placements, advance stage, mark placed, stage history, invoice create/list/send, record payment, fail guarantee. Anyone with `USER_READ` in a tenant that has the module can list every candidate and download every CV. Anyone with `USER_UPDATE` can record payments or mark placements as placed | `RecruitmentAgencyController.java` |
| F2 | **P0** | **No stage control on placements.** `advance-stage` takes any non-blank text as the new stage, so a caller can move a placement straight to `PLACED` with no salary and no fee. `generateInvoice` then reads a null fee and fails with a server error. Stage names are not validated anywhere | `AdvanceStageRequest.java`, `RecAgencyPlacement.moveToStage`, `RecruitmentAgencyService.generateInvoice` |
| F3 | **P0** | **`markPlaced` has no guard.** It does not check the current stage or whether the placement is already terminal, so it can re-run on a `PLACED`, `WITHDRAWN` or `FAILED_GUARANTEE` placement and overwrite the fee and `placedAt`. Only the requisition's `markFilled` check stops a second placement, and it fails with an unhandled `IllegalStateException` after other work has run (the transaction rolls back, but the caller sees a server error). The fee percentage used is not stored on the placement, only the amount (the percentage appears in a history note) | `RecAgencyPlacement.markPlaced`, `RecruitmentAgencyService.markPlaced` |
| F4 | **P0** | **Payments are not safe.** No check that the invoice is in a payable state, no overpayment limit, no idempotency key. The payment journal uses a fresh random key per call, and the code comment says a second click posts twice. The invoice entity has no `@Version`, so two payments recorded together can overwrite each other's total | `recordPayment`, `postPaymentJournal`, `RecAgencyInvoice.recordPayment` |
| F5 | P1 | **Ledger posting failures are swallowed.** Journal posting is wrapped in `catch (Exception)` and logged. If the chart of accounts lacks codes 1100, 4000 or 2100, the invoice is created and nothing is posted, with only a log warning. Account codes are hard-coded | `postInvoiceRevenueJournal`, `findAccountByCode` |
| F6 | P1 | **Concurrency.** Only `RecAgencyClient` has `@Version`. Requisition, candidate, placement and invoice have none | `grep @Version` |
| F7 | P1 | **Guarantee is a flag, not a process.** `failGuarantee` sets a stage and flags the invoice `creditNoteRequired`. No claim record, no evidence, no replacement, no refund, no credit note, no approval. It finds the invoice with `invoiceRepo.findAll()`, loading every tenant's invoices into memory. The scheduler has no replacement logic and no unhappy-path trigger, as its own comments say | `RecruitmentAgencyService.failGuarantee`, `RecAgencyGuaranteeScheduler` |
| F8 | P1 | **Scheduler robustness.** One `@Transactional` covers all tenants, so one bad row rolls back every tenant's sweep. No lease, so two app instances would both run it (the Recruiter module has a scheduler-lease pattern and test to copy). The guarantee end date is `LocalDate.now()` at placement, not the candidate's start date | `RecAgencyGuaranteeScheduler`, `RecAgencyPlacement.markPlaced` |
| F9 | **P0** | **Candidate privacy.** No consent or lawful-basis record, no purpose, no retention, no deletion, no duplicate detection (email is not unique), no audit of CV downloads, no restriction by vacancy or pool. The CV download always names the file `cv.pdf`, whatever the real type. Candidate skills are one free-text field | `RecAgencyCandidate`, `downloadCv`, V222 |
| F10 | P1 | **Submission has no evidence.** Nothing records what the client was sent: no frozen CV version, no candidate authority to share, no client acknowledgement, no introduction date, no duplicate-introduction warning. If the CV is replaced later, there is no record of what the client saw | `submitCandidate`, `uploadCv` |
| F11 | P1 | **Client portal leaks internal notes.** Portal placement and requisition responses include the `notes` field. The service writes internal text there (for example "Requisition filled by another candidate", guarantee failure reasons). The client should only see client-facing information | `RecruitmentAgencyPortalDataService.toPlacementResponse` / `toRequisitionResponse` |
| F12 | OK | **Portal isolation looks sound for what it exposes.** Every data call checks an active grant for the (user, client) pair, requisitions are checked to belong to that client, revocation takes effect on the next request, and the candidate pool is not exposed (names of submitted candidates only). Weaknesses: the client lookup by id is not tenant-scoped (safe only because of the grant check), and the portal is read-only (no feedback, accept/reject, CV view or requisition request) | `RecruitmentAgencyPortalDataService.requireAccess` |
| F13 | P1 | **Module guard missing on portal controllers.** Both portal data and auth controllers are on the known "no module guard" allow-list, so a client can still use the portal after the agency's module subscription ends. *Not verified:* whether another filter covers it | `controllers-without-module-guard.txt` lines 214-215 |
| F14 | P1 | **Fees are one number.** The fee is `offeredSalary x percentage` from the client or the agency default. No agreement, minimum fee, tier, retained milestones, price-book version, remuneration basis or approval for fees outside terms. VAT comes from `VatRateProvider` (good, not hard-coded) | `RecAgencyPlacement.markPlaced`, `RecAgencyProfile` |
| F15 | P1 | **Own invoice table.** The module has its own invoice and payment tables rather than using the shared Invoicing module, and posts journals directly. The plan says Invoicing owns customer invoices | `RecAgencyInvoice`, `RecAgencyPayment` |
| F16 | P1 | **Module key and entitlement.** Code and permissions use `recruitmentagency`. I found no migration registering that key in `tenant_modules` (V40 does it for `recruiter`). *Not verified:* where entitlement is actually granted. Needs a check in the module catalogue before the key is renamed | grep of migrations |
| F17 | P2 | **No tests at all** for any rule above. The Recruiter module's 40 test classes show the house pattern (pure rule classes plus tenant tests) | `src/test` |
| F18 | P2 | **Regulatory profile absent.** No PEA/TES registration record, no certificate, no expiry, no compliance alerts. (Nothing charges candidates today, so there is no fee-to-work-seeker problem yet) | whole module |

Verified in the other direction: tenant ownership checks are present on every service lookup I read (`findByTenantAndId`, `findActiveById`), invoice numbers are per client from a tenant sequence, one invoice per placement is enforced by a database unique constraint as well as in code, and a candidate can only be submitted once per requisition (unique constraint).

## 4. The 25 engines against the code

| # | Engine | Today |
|---|---|---|
| 1 | Agency profile and configuration | Partial: name, registration number, contact, logo, default fee. No branches, operating models or regulatory records |
| 2 | Client CRM and account management | Partial: one contact, fee override, guarantee days, active/inactive/deleted. No contacts list, lifecycle, notes, history |
| 3 | Agreements and mandates | None |
| 4 | Vacancy and requisition management | Partial: open, filled, cancelled, reopened, on hold. No client approval, no priority, no confidentiality |
| 5 | Job advertising | None |
| 6 | Candidate CRM and talent pools | Minimal: flat record, name/skills search. No pools, lifecycle, consent, duplicates |
| 7 | Candidate application and career portal | None (client portal only) |
| 8 | CV parsing and document intelligence | None (CV file stored via Evidence) |
| 9 | Search, matching and recommendation | LIKE search on name and skills only |
| 10 | Screening, assessment, interviews | None |
| 11 | Reference and background verification | None |
| 12 | Shortlisting and client submission | Partial: submit a candidate; no evidence, consent, review or client response |
| 13 | Interview coordination and feedback | None |
| 14 | Offer and placement | Partial: placement and fee; no offers |
| 15 | Guarantee and replacement | Partial: end date, daily completion sweep, failure flag |
| 16 | Pricing and fee engine | Minimal: percentage of salary |
| 17 | Commission | None |
| 18 | Billing, payments, credit control | Partial: invoice, send, payment, journals; no credit note, refund, dispute, reminders |
| 19 | Temporary workforce | None |
| 20 | Client portal | Partial: read-only requisitions, placements, invoices |
| 21 | Candidate portal | None |
| 22 | Communication and automation | Invoice and invite emails only |
| 23 | Analytics and profitability | None |
| 24 | Compliance, privacy, governance | None |
| 25 | Governed AI | None |

## 5. Recommendation

1. **Build a hardening patch first** (Phase 0), before any new feature, because F1 to F4 and F9 are exposure or money risks in code that is already live.
2. **Then Phase 1** (agreements, consent records, candidate/application split, submission evidence), because everything later depends on those records.
3. **Copy, do not import,** the Recruiter module's rule classes (consent, retention, CV access, screening, verification, offer, audit) into the agency package, adjusted for multi-client use.
4. **Do not rename the module key yet.** Confirm first where entitlement is granted (F16).

### Proposed hardening patch (no new features)

- Replace every `USER_*` check with recruitment permissions, and add finer ones (candidate read, CV download, placement manage, billing manage), with a migration granting them to roles that hold `RECRUITMENTAGENCY_MANAGE` today so nobody loses access.
- Stage whitelist and transition rules for placements. `PLACED` only reachable through `mark-placed`. `mark-placed` refuses terminal or already-placed placements. Store fee percentage and basis on the placement. Return clear 409s instead of server errors.
- Payments: payable-state check, overpayment limit, idempotency key, payment id as the posting key, row version on invoices.
- Row versions on requisition, candidate, placement and invoice.
- Replace `invoiceRepo.findAll()` with a targeted query.
- Remove internal notes from portal responses.
- CV download: correct filename and type, audit entry, and a permission of its own.
- Guarantee scheduler: one transaction per tenant, lease against double runs.
- First test suite (rule classes and tenant isolation, in the style of the Recruiter tests).

Needs: one migration (next free is V1057). As with earlier patches, the Java would be written without being compiled or run by me.

## 6. Decisions needed before Phase 1

From your plan, only two choices are ticked so far: permanent recruitment and executive search at launch. Still open: TES timing, which portal comes first, sourcing approach (own database vs job boards), and pricing approach (templates vs fully configurable). These do not block the hardening patch.
