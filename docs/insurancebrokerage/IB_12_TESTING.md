# Insurance Brokerage: testing

## 1. What exists

**Java (11 files, `platform/src/test/java/za/co/handyflow/platform/insurancebrokerage/domain/rules/`):** `InsBrokRulesTest`, `InsBrokCreditNoteTest`, `InsBrokCreditOnCancelTest`, `InsBrokClawbackProposalTest`, `InsBrokSplitTest`, `InsBrokSplitDatesTest`, `InsBrokAdviserStatementTest`, `InsBrokBranchIncomeTest`, `InsBrokDocumentTest`, `InsBrokClientPortalTest`, `InsBrokWiringTest`.

The rules tests are plain unit tests of `InsBrokRules` and the sibling rule classes. `InsBrokWiringTest` reads source files as text and asserts that guards are present (rights on controllers, history calls, the cancel path); it catches accidental removal, not behaviour.

**Web (23 files, `handyflow-web/src/pages/insurance-brokerage/*.logic.test.ts`):** branches, history, income, statement, statements, statementCsv, complaints, advice, client360, onboarding, claims, profile, renewals, endorsements, leads, commission, fees, relationships, adviser, clientlink, quotes, representatives, splits.

## 2. Running them

Server (needs Maven Central access):
```
cd platform
mvn -q test -Dtest='InsBrok*Test'
```
Web:
```
cd handyflow-web
npx vitest run --environment jsdom src/pages/insurance-brokerage
npx vitest run --environment jsdom src/pages/settings
npx tsc --noEmit -p tsconfig.app.json
```
The type check carried a baseline of 38 existing errors at patch 0934; a new patch should not add to it. It takes several minutes.

## 3. What each patch checked (as reported with the patch)

Patches were checked in a workspace that could not run Maven, so Java rule tests were run on a stub harness, migrations were applied twice on a scratch PostgreSQL, and mutation checks (break the rule, confirm a test fails) were used for new rules. The owner's own Maven run is the authoritative result.

## 4. What has never been run

- The full Maven suite (Spring context, Mockito services, Hibernate mapping)
- A real posting to the ledger, real file storage, real mail
- The scheduled job at its real time
- Screens in a browser, a live request, the real security filter chain
- The Java mapping of the income query's `fact_date` column
- Any load, timing or rate-limit test of the public client page

## 5. Gaps worth closing

| Gap | Why it matters |
| --- | --- |
| Service tests with Mockito for `InsBrokCommissionInvoiceService` (payments, ledger failures) | Money paths rely on source-level wiring tests and rules tests |
| Controller security tests for each right | Rights are checked by reading source, not by a request |
| An integration test applying all migrations on PostgreSQL | Migrations were applied by hand on a scratch database |
| A browser test of the client page | Visual and keyboard checks have not been done |
| Scheduler test | The 10:30 job is untested end to end |

## 6. Manual acceptance script

Use the first-month list in `IB_09` section E on a practice company before real use.
