# Warehousing: testing

## What exists
- **Java:** 88 test files under `platform/src/test/java/za/co/handyflow/platform/warehousing/` (rules, transfer orders, kitting, un-kitting, labels (ZPL), pick waves, cold-chain, services with mocks, accrual, billing, FEFO, tariff book, billable days, webhooks, outbox, packages, portal invoice visibility, `WhsePortalIsolationTest` from 0938 and `WhseFinerRightsWiringTest` from 0940 and `WhseFinerRightsSlice2WiringTest` from 0941 and `WhseLedgerSafetyTest` from 0943 and `WhseManualAllocationRulesTest` from 0953).
- **Web:** 43 test files (`WhseLabour.test.tsx` from 0993, `WhseCluster.test.tsx` from 0989, `WhsePlateContents.test.tsx` from 0987, `WhseCold.test.tsx` from 0985, `WhseWaves.test.tsx` from 0982, `WhseLabels.test.tsx` from 0979, `WhseUnkit.test.tsx` from 0977, `WhseKitting.test.tsx` from 0975, `WhseTransfers.test.tsx` from 0973, `PalletsOnReceipt.test.tsx` from 0967, `WhseRightsSlice4.test.tsx` from 0966, `WhsePalletsField.test.tsx` from 0965, `WhseActivityBilling.test.tsx` from 0963, `WhseManualAllocation.test.tsx` from 0962, `whsePermissions.test.ts` from 0942, `WhseLotTrace.test.tsx` from 0944) under `handyflow-web/src/pages/warehousing` and `warehousing-portal`.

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
| Two real transactions racing for the last unit | Needs a database (Docker). 0943 adds the checks that need none (`WhseLedgerSafetyTest`) and the database behaviour was shown by hand: a stale-version update changes no row, and an over-allocating update is refused by `chk_whse_inventory_nonneg` |
| Recall drill (batch to every receipt, location, order and customer) | **The feature does not exist.** Blocking a lot returns only the open orders holding it. A trace report would be a new feature, not a test |
| Accrual after a long outage | The nightly job re-checks the last 3 nights only (`CATCH_UP_DAYS`); a longer outage is made up with the 0945 back-fill endpoint by hand. A weekend is covered |
| Controller security tests per right | Rights are checked by reading |
| Migration integration test on PostgreSQL | Applied by hand only |
| Load: 100 scanners, 10,000 order lines a day | Not measured |
