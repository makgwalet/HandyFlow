# Accountant: testing and quality

What is tested, what is not, how to run it, and what has and has not been run against a real database.

## 1. Strategy

| Layer | Approach | Why |
|---|---|---|
| Rules (`*Rules` classes) | Plain JUnit, no Spring, no database | Every business rule is a pure function, so each one has a fast, exact test. This is where most of the tests live (see the totals in section 2) |
| Source scans | JUnit reads the controllers, migrations or sources as text | Guards structural promises that are easy to break by accident: every endpoint has the right permission, every permission is created and granted, no two beans share a name |
| Services | Mockito | The money paths (journals, fee notes, posting) and the access paths (visibility, portal tenant scope) |
| Screens | Vitest for the pure logic behind each screen (`*.logic.ts`) and a few component tests | Logic is separated from rendering so it can be tested without a browser |
| SQL | Applied to a real PostgreSQL 16 by hand | Migrations and the trigger behaviour. The services' own queries are exercised only when the app runs |

## 2. Inventory (generated)

Counts come from the test sources by `docs/accountant/tools/generate-reference.py`. "Mockito (needs Maven)" classes need the project's full test dependencies; "plain" classes need only JUnit.

<!--GEN:TESTS-->
#### Backend (`platform/src/test/java/.../accountant`)

| Test class | Tests | Runs in |
|---|---|---|
| `AccountantLegacyRetirementTest` | 3 | plain |
| `AccountantPeriodPermissionTest` | 2 | plain |
| `AccountantPermissionSplitTest` | 3 | plain |
| `AccountantReadSplitTest` | 4 | plain |
| `AccountantTaxDocumentGuardTest` | 4 | plain |
| `BeanNameClashTest` | 1 | plain |
| `AccComplianceSignalSourceTest` | 4 | plain |
| `AccWorkpaperServiceTest` | 7 | Mockito (needs Maven) |
| `AccountantFinanceVisibilityTest` | 3 | Mockito (needs Maven) |
| `AccountantJournalAndFeeNoteTest` | 13 | Mockito (needs Maven) |
| `AccountantPortalDeadlinesTest` | 2 | Mockito (needs Maven) |
| `AccountantPortalTenantScopeTest` | 3 | Mockito (needs Maven) |
| `AccountantPostingServiceTest` | 9 | Mockito (needs Maven) |
| `AttentionTrendRulesTest` | 7 | plain |
| `BranchRulesTest` | 5 | plain |
| `ClientAccessRulesTest` | 3 | plain |
| `ClientGroupRulesTest` | 4 | plain |
| `ClientLifecycleRulesTest` | 12 | plain |
| `ClientLinkRulesTest` | 7 | plain |
| `ClientRiskRulesTest` | 13 | plain |
| `DocumentChecklistRulesTest` | 9 | plain |
| `EngagementRulesTest` | 8 | plain |
| `FicaProfileRulesTest` | 11 | plain |
| `GroupStatementRulesTest` | 3 | plain |
| `PeriodCloseRulesTest` | 7 | plain |
| `PostingStatusRulesTest` | 4 | plain |
| `PracticeAttentionRulesTest` | 9 | plain |
| `PracticeServiceRulesTest` | 8 | plain |
| `RiskRuleRulesTest` | 9 | plain |
| `TaxInvoiceRulesTest` | 12 | plain |
| `TaxRuleRulesTest` | 8 | plain |
| `UsageRulesTest` | 5 | plain |
| `WorkpaperReviewRulesTest` | 13 | plain |
| `AccDocFixtures` | 0 | plain |
| `AccountantDocumentsTest` | 19 | plain |
| **Total** | **234** | 29 plain classes, 6 Mockito classes |

#### Frontend (`handyflow-web/src/pages/accountant`)

| Test file | Tests |
|---|---|
| `ClientSignoffPanel.test.tsx` | 5 |
| `PracticeServices.test.tsx` | 6 |
| `branches.logic.test.ts` | 2 |
| `clientSignoff.logic.test.ts` | 5 |
| `documentChecklist.logic.test.ts` | 3 |
| `downloadPdf.test.ts` | 3 |
| `ficaProfile.logic.test.ts` | 7 |
| `legacyPermissionUse.test.ts` | 1 |
| `lifecycle.logic.test.ts` | 4 |
| `practice.logic.test.ts` | 5 |
| `practiceTrend.logic.test.ts` | 5 |
| `riskRules.logic.test.ts` | 7 |
| `taxDocuments.logic.test.ts` | 5 |
| `taxRules.logic.test.ts` | 2 |
| `usage.logic.test.ts` | 3 |
| **Total** | **63** |
<!--/GEN:TESTS-->

## 3. The source-scan tests, and what they promise

| Test | Fails when |
|---|---|
| `AccountantPermissionSplitTest` | A write endpoint does not name exactly one new write permission, the migration does not create, describe or grant a permission, or the count of legacy-write endpoints changes unexpectedly (**59**) |
| `AccountantReadSplitTest` | Same, for the read split (**52** legacy-read endpoints) |
| `AccountantLegacyRetirementTest` | Any accountant endpoint accepts a legacy permission without a replacement |
| `legacyPermissionUse.test.ts` | Any screen checks a legacy permission without the replacement |
| `AccountantPeriodPermissionTest` | The period close and reopen endpoints, permissions or grants drift from the migration |
| `AccountantTaxDocumentGuardTest` | An issue path for a tax document skips the client access check or the gate |
| `BeanNameClashTest` | Two beans end up with the same Spring bean name (the app would not start) |

**When you add an endpoint**, the scan counts change on purpose. Endpoints guarded **only by new permissions** (not the legacy ones) do not change the 59 and 52 counts. If you add a legacy-accepting endpoint, update the number in the test and say why in the commit.

## 4. Running the tests

From `platform/`:

```
mvn test                                              # everything
mvn test -Dtest='Accountant*Test'                     # the accountant source scans and service tests
mvn test -Dtest=AccountantJournalAndFeeNoteTest       # one class
mvn test-compile                                      # compiles every test, 1,973 files at last run
```

From `handyflow-web/`:

```
npx tsc --noEmit -p .                                 # type check
npx vitest run src/pages/accountant                   # the accountant screen tests
npx vitest run src/pages/accountant/usage.logic.test.ts
```

## 5. What has been run, and where

| Check | Result | Where |
|---|---|---|
| Whole backend compiles | Yes, 8,722 main and 1,973 test source files | Your machine, 2026-12-03 |
| App starts, Flyway applies V1081 to V1094, Hibernate validates every accountant entity | Yes, started in 168 seconds | Your machine, 2026-12-03 |
| Plain JUnit classes | Pass | Sandbox harness (JUnit stubs) |
| Mockito classes | **Not run in the sandbox** (Maven is offline there). They compile on your machine; **run `mvn test` to confirm they pass** | Your machine |
| Migrations V1088 to V1094 | Applied twice (re-runnable) on PostgreSQL 16; immutability triggers refused update and delete; the legacy-retirement script ran as a dry run, then applied, and skipped roles missing permissions | Sandbox, stub tables |
| Service SQL (usage measuring, attention counts, assessment record and history, readiness queries, group and branch overviews) | **Not exercised** until the app runs against a real database and someone uses the screens | Open |
| Screens | Usage, Risk rules and FICA profile rendered in a real browser at desktop and phone width, light and dark. The other polished screens were only type-checked | Sandbox |
| Frontend type check | Clean at last run | Sandbox |

### Checking the SQL against a real schema (patch 1028)

`docs/accountant/tools/check-sql-against-schema.py DBNAME` runs `EXPLAIN` on every literal SQL string the Accountant services pass to `jdbc` (232 at the time, 2 skipped as dynamic) and checks every mapped entity column against the real tables. It writes nothing. Point it at a scratch database with all migrations applied, or at a restored copy of real data, never at production.

Result on 26 Dec 2026, against a scratch database built from all 1,476 migration files (one file, `V375_10`, errored only because of file ordering in the script): 230 statements fine, 0 with errors; 17 entities and 272 mapped columns, 0 problems. Renaming one column on purpose made it report 20 statements and 1 entity, and renaming it back cleared them. It cannot see wrong values or a statement that fails only for certain parameters, so it does not replace running the screens.

## 6. Known issues

- **11 failing frontend tests that are not from this work**: `ClientSignoffPanel.test.tsx` and `PracticeServices.test.tsx` fail with "document is not defined". They already failed seven commits earlier, so the Vitest environment for component tests (a jsdom setup) is the likely cause. The pure logic tests are unaffected. Check it on your machine and, if it reproduces, fix the test environment before relying on component tests.
- **Mockito-based tests were never run by the author.** If one fails, the cause is more likely a mock set-up detail inside the test than the service. Two such compile problems already surfaced and were fixed (generic `visible()` stubbing in `AccountantFinanceVisibilityTest` needed `doReturn`).

## 7. Gaps worth closing

| Gap | Why it matters |
|---|---|
| No integration test that boots Spring and exercises the accountant endpoints against a database | The service SQL is the largest untested surface. A Testcontainers PostgreSQL test per service family (usage, attention, risk assessments, lifecycle readiness) would close it |
| No end-to-end browser test of the new screens | Rendering was checked by hand once; a regression would not be caught |
| Journal create, approve and post, fee-note generation and the fee note PDF have limited service tests | Money paths |
| The portal's other client-only lookups (fee notes, upcoming-deadline count, requests) | Defence in depth: the deadline lookup is tenant-scoped on its own; the others rely on the access check before them |
| Tax deadline rules are not tested against SARS dates | The tests pin what the code does, not what SARS requires. Needs the named tax practitioner |

## 8. Before you release

1. `mvn test` green on the accountant classes at minimum.
2. `python3 docs/accountant/tools/generate-reference.py --check` reports up to date.
3. Start the app against a copy of production data; confirm the migrations apply and Hibernate validates.
4. Click through the checklist in [07-USER-GUIDE.md](07-USER-GUIDE.md#9-walk-through-checklist-after-a-release).
5. Run `check-legacy-readiness.sql` and review who holds the four sensitive permissions before removing any legacy permission.
