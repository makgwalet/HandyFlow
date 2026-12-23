# Warehousing: testing

## What exists
- **Java:** 70 test files under `platform/src/test/java/za/co/handyflow/platform/warehousing/` (rules, services with mocks, accrual, billing, FEFO, tariff book, billable days, webhooks, outbox, packages, portal invoice visibility, `WhsePortalIsolationTest` from 0938 and `WhseFinerRightsWiringTest` from 0940 and `WhseFinerRightsSlice2WiringTest` from 0941).
- **Web:** 25 test files (`whsePermissions.test.ts` from 0942) under `handyflow-web/src/pages/warehousing` and `warehousing-portal`.

## Running
```
cd platform
mvn -q test -Dtest='Whse*Test'
cd ../handyflow-web
npx vitest run --environment jsdom src/pages/warehousing
```

## Never run by the authors of these documents
The workspace used for these patches cannot reach Maven Central, so no warehousing Java test, Spring context, Mockito service test or Hibernate mapping has been run there. The suites above are unverified until you run them. Database behaviour (triggers, the reconciliation view, migrations V599 to V637) has not been exercised here either.

## Gaps
| Gap | Why it matters |
| --- | --- |
| Two-thread last-unit allocation test | The plan asks for it; not found |
| A full recall drill test (batch to every receipt, location, order) | The plan's target is under 5 seconds |
| Weekend back-fill of accruals | `WhseBillableDayAccrualTest` exists; check it covers a Saturday-Sunday gap |
| Controller security tests per right | Rights are checked by reading |
| Migration integration test on PostgreSQL | Applied by hand only |
| Load: 100 scanners, 10,000 order lines a day | Not measured |
