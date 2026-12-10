# 19 — Testing and acceptance

## 1. Inventory (counted 2026-12-10)

| Area | Where | Count |
|---|---|---|
| Firm back end | `platform/src/test/java/.../auditpractice` | 45 files, 219 `@Test` |
| Business back end | `platform/src/test/java/.../auditor` | 14 files, 93 `@Test` |
| Cross-module | `internalaudit/ExternalShareRulesTest` (4), `FindingExternalScopeTest` | |
| Firm front end | `handyflow-web/src/pages/auditpractice` | 278 tests (`it`/`test`) |
| Business front end | `pages/external-audit` (9), `pages/auditor-portal` (13), `pages/settings` auditor panels (22) | 44 |

### What the back end tests cover

| Kind | Examples |
|---|---|
| Pure rules (no Spring) | Engagement moves, workpaper moves, sample selection (16), alerts (9), confirmation links (8), joint audit, planning, PBC, statements, journals, irregularities, file assembly, security incidents, releases, roll-forward, evidence files (SHA-256 test vector), export names |
| Structure guards | `AuditPracticeTenantScopeTest` (every statement has `tenant_id`), `BeanNamesAreUniqueTest`, `AuditorRepositoryTenantScopeTest`, `ExternalAuditPermissionsTest` |
| Business side | Grant rules and expiry, share rules, evidence request and query state, dashboard builder, engagement, invite rules, **portal isolation (15)** |

### What is not covered
- Endpoint tests that act as another tenant (F7 open).
- Spring context wiring in the build workspace (the owner's `mvn spring-boot:run` proved start-up).
- Real email, real file storage, zip contents, PDF output.
- Browser end to end tests.
- Performance and load.
- Accessibility audit of the screens.

## 2. Commands

Owner machine (from `platform/`):

```
mvn test
mvn test -Dtest=AuditPracticeTenantScopeTest,BeanNamesAreUniqueTest
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Front end (from `handyflow-web/`):

```
npx vitest run src/pages/auditpractice src/pages/external-audit src/pages/auditor-portal
npx tsc --noEmit
```

Build workspace helpers (not part of the product): a scripted runner for pure rules classes, a syntax check, and a scratch Postgres used to run every migration twice and exercise each refusal.

## 3. Latest full run (owner, 2026-12-10 13:56)

`Tests run: 5794, Failures: 6, Errors: 0, Skipped: 0`, 23 min. **None of the six is in these modules.**

| Failing test | Cause | Action |
|---|---|---|
| `ArchitectureVerificationTest` | Boundary violations in `accountant`, `invoicing`, `fleet`, `fuel`, `supplychain`, `notifications`, `catalogue` and others. No mention of `auditpractice`, `internalaudit` or `auditor` | Owner of those modules |
| `internalaudit.MethodologyRulesTest.engagementRoutes…:77` | Expects 3 engagement routes, controller has 9 after earlier patches | Update the expected count |
| `UsageRulesTest.bytesText` | Locale prints `12,4 MB` | Set test locale |
| `TaxRuleRulesTest`, `ChangeDetectionRulesTest`, `ProviderRulesTest.scopes` | Unrelated modules | Their owners |

To confirm they pre-date this work, run those six on the commit before patch 0637.

## 4. Acceptance criteria (release gate for these two modules)

| # | Criterion | Evidence |
|---|---|---|
| A1 | App starts; Flyway at latest | Start log |
| A2 | Tenant-scope and bean-name tests pass | `mvn test` |
| A3 | No new failure in a full run beyond the known unrelated ones | Run output |
| A4 | Front-end tests and `tsc` pass | vitest, tsc |
| A5 | Manual checks in §5 pass | Signed table below |
| A6 | Two tenants test: user of firm B cannot read any firm A record by id | Manual or endpoint test |
| A7 | Auditor of business A cannot see business B or unshared items | Manual |
| A8 | Nothing is sent externally except through the stated flows (invite, confirmation email if used, reminder email if enabled) | Mail log |

## 5. Manual acceptance scripts

Use two firms (F1, F2), two businesses (B1, B2) and one auditor user.

**M1 Firm set-up.** F1 admin saves the firm profile, adds an office and two members. Expect: appears in lists; F2 sees none of it.

**M2 Client and engagement.** Add a client with one entity and a contact; create an AUDIT engagement; add acceptance; add a team member; declare a threat then resolve it. Expect: history shows each action with your name.

**M3 Completed engagement locks.** Move an engagement to Completed. Expect: team editing hidden; a post-assembly change can still be logged.

**M4 Evidence upload.** Upload a PDF to an evidence record, then a second file. Expect: version 1 and 2, hashes shown short; removing the evidence is refused; upload a `.exe` renamed to `.pdf`, expect refusal; upload 11 MB, expect refusal. Open the access log: two file opens appear once you download.

**M5 Export.** Export the engagement. Expect: zip with `index.txt` and JSON files including `evidence-files.json`; an EXPORT row in the access log with your name.

**M6 Access log.** Open the same workpaper twice within 10 minutes: one VIEW row. Open as read-only user: not allowed to see the log.

**M7 Client link.** F1 creates a link code. B1 enters it with 30 days; link ACTIVE. Enter a wrong code 10 times from B2; expect HTTP 429. F1 reads B1's shared items: nothing until B1 shares something.

**M8 Share, then read.** B1 shares one evidence item. Firm sees it. B1 withdraws it. Firm no longer sees it. Auditor invited by B1 sees the same.

**M9 Request bridge.** F1 sends a PBC item. B1 sees an evidence request raised by the firm; B1 answers; F1 reads the file, approves.

**M10 Release.** F1 issues a report and releases it. B1 sees it under From your auditors and acknowledges. B1 stops documents; F1 cannot release another.

**M11 Confirmation link.** Make a confirmation link, open `/confirm/<token>` in a private window, answer. Expect one answer only; a second attempt says no longer open; F1 accepts it into the register.

**M12 Roll-forward carry.** Issue a management letter with an open point, roll the engagement forward. Expect a DRAFT letter with the unresolved point.

**M13 Security incident.** Record an incident with unknown personal information, assess it as yes, set a notified date, try to change the description (refused), close it with a note.

**M14 Ratios.** Create statements from a trial balance. Expect ratios with the formula text; no current ratio.

**M15 Reminder (only after enabling).** Set an issued report older than 50 days with no assembly. Expect one email per firm; none again within a week.

**M16 Auditor portal.** Register from an invite, log in, see only B1; raise a request; B1 answers; approve. Revoke the grant; the auditor loses access at once.

**M17 Cross-tenant.** As F2, call `GET /api/v1/audit-practice/engagements/{F1's id}/export` and a workpaper detail. Expect 404 or 403, never data.

Record each as Pass, Fail or Not run with date, tester and note.

## 6. Defect handling
Report with: the module, the screen or route, what you did, what you expected, what happened, the tenant (not data). Anything that shows data across tenants is **severity 1** and stops release.
