# HR & Payroll: testing and quality

## What exists

| Layer | Count | Where |
| --- | --- | --- |
| Java tests for HR | 179 files | `platform/src/test/java/za/co/handyflow/platform/hr` |
| Web tests for HR | 64 files | `handyflow-web/src/pages/hr/*.test.ts(x)` |
| Rules tests | most `*Rules` classes | pure; run without Spring or a database |
| Service tests | Mockito-based `*ServiceTest` | need Mockito |
| Wiring (source-reading) tests | `*WiringTest` | read the source text to pin a rule (for example "the right is declared on the endpoint") so a later edit that removes it fails the build |
| Guard tests | `HrEndpointGuardTest` (names the endpoints that accept any signed-in person), `PublicPathsPinnedTest`, `HrPermissionsWiringTest` | fail the build when an endpoint's exposure changes without a deliberate edit |
| Calculator tests | `PayrollEngineAveragingTest`, `PayrollEngineLeavePayTest`, `PayrollEnginesShareCalculatorTest` (HR and Payroll Bureau use the same `SarsPayeCalculator`), `PayrollServiceTest`, `PayslipOvertimeWiringTest` | regressions on PAYE, UIF, SDL, ETI, averaging, leave pay, the overtime line |
| Database integration | `HrSchemaIntegrationTest` | real Postgres 16 in a container: parental pool limits, locked history, one share per person per pool, sign-in pause table, `uif_base` column. **Written but never run** (needs Docker) |

## Commands

```
# HR Java tests
mvn test "-Dtest=za.co.handyflow.platform.hr.**"
# calculators, PDFs, architecture and guards
mvn test "-Dtest=PayrollServiceTest,PayrollEngineAveragingTest,PayrollEngineLeavePayTest,PayrollEnginesShareCalculatorTest,ArchitectureVerificationTest,HrEndpointGuardTest,PublicPathsPinnedTest"
# with Docker running
mvn test "-Dtest=HrSchemaIntegrationTest"
# web
cd handyflow-web && npx vitest run --environment jsdom src/pages/hr
# type check (baseline 38 existing errors; takes a few minutes)
npx tsc --noEmit -p tsconfig.app.json
```

## Conventions

- **Rules are pure** and tested with plain JUnit and AssertJ.
- Money is `BigDecimal` and rounded with an explicit mode; tests state the expected figure.
- Dates come from `BusinessTime.sastToday()`; tests pass a date rather than reading a clock.
- Anything that holds an identity number is tested for **not being logged or cached**.
- A rule that is a **promise to the user** (off by default, never edited, never shown to employees) gets a test that reads the source or the schema and fails if it is weakened.
- Mutation checks: break the rule on purpose and confirm a test fails; used during the audit patches (each patch note says how many were caught).

## What has never been run in this workspace

Maven, Spring, Mockito and Hibernate tests; real mail; real PDF and ZIP output; file storage; timings of a large pay run; Docker tests; screens in a browser; a live request through the real security chain. Each patch note in `HR_AUDIT_FIX_LOG.md` says what was and was not run. **The build passing is not a statement of production readiness.**

## Suggested acceptance pass before going live

1. Run all of the above on the owner's machine.
2. Practice company: two full months of runs with an adviser checking the PAYE, UIF and SDL of a sample against their own working.
3. Open one of each PDF (payslip with and without overtime, EMP201, letter, tax certificate).
4. Try each switch on and off.
5. Walk each role (employee, manager, HR officer, preparer, approver, finaliser, exporter, configurer) through its guide in `HR_14` and confirm they can do their task and **cannot** do the next role's.
6. Restore a backup into an empty database with the key.
