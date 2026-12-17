# POS — acceptance runbook for patches 0654 to 0702

Written 2026-12-17. This is the one list of what to run and look at, in order, after applying the patches. Nothing in it has been run by me: this workspace has no Maven, no Spring and no browser. I checked pure rules classes and migrations on a scratch database, and the front end with its own tests. Everything else below is yours to confirm, and the first run is the likeliest place for a fix.

Apply in number order with `git am -3`. Use a test tenant, not a live shop.

## 1. Build and automated checks

1. `mvn -pl platform test -Dtest='Pos*Test,StockFacadeImplTest,SupplyChainStockTest,StockLinesTest,CrmFacadeImpl*Test,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`
   - New Java tests since 0664 have never been compiled by me. A compile error is more likely than a logic failure.
   - Likeliest to need a fix: the JPQL queries (sales-by, reconciliation, margin, attention, customer search, customer history); the new POS-to-CRM module dependency (0701); `AuthorityCatalogueCoverageTest` (only if a permission was added: `POS_VOID` in 0666, V1325).
2. Front end: `cd handyflow-web && npx vitest run --environment jsdom src/pages/pos src/navigation` (130 tests pass in my workspace) and `npx tsc --noEmit -p .`
3. Start the app once so Flyway applies **V1317 to V1336**. Every migration is re-runnable and I ran each twice on scratch Postgres. A failure here is most likely a column or table name that differs from my stand-in tables.

## 2. Before turning anything on: nothing should have changed

Every new behaviour is off by default. With every setting off, do each of these once and compare with how POS behaved before:

- Sell a cash item, a card item, and a split sale; open a session and close it; refund one item; void one sale.
- Print or view a receipt.
- Cash-up variance on a test session is the same as before (0689 changed how expected cash is worked out; with movements off the figure must be identical).

If any of these differ, stop and tell me which; it is a bug, not a setting.

## 3. Switch on one setting at a time (POS Settings)

| Setting (patch) | What to check |
|---|---|
| Price and discount control (0656) | A cashier without manager rights cannot change a price or discount past the limit; a manager can |
| Accurate cash-up (0658) | Close a session with a cash sale, a refund and a void; the expected cash and variance match a count by hand |
| Refund limit (0660) | A refund above the limit is refused for a refunder, allowed for a manager; reason code is required |
| Ledger posting and "take refunds off" (0661) | Close a session; the journal reaches Accounting with the default codes 1010, 4000, 2100; check VAT |
| Stored receipts (0665) | A reprint is logged and shows as a copy |
| Several tills (0672 to 0679) | Two tills, one session each, Z-report per till, a sale at each |
| Record payments (0677) | A split sale has one record per tender; a refund and a void leave matching records |
| Cash in / out (0689, 0690) | A drop and a paid-out change expected cash; a paid-out needs a reason; a double tap records once |
| Exchanges (0696, 0697) | Sell an item; refund-and-exchange for a dearer item; two linked rows, one new payment for the difference only |
| Allow negative stock (0668) | Only after a stock switch: a sale below zero is refused when off, goes through when on |

## 4. Stock switch to Supply Chain (0667 to 0670)

Do this only on a test tenant, and read the panel's reconciliation before and after. Switching is the one step with real consequences. POS stock tables stay read-only afterwards and are not dropped (S-6). Confirm: a sale takes stock from the Supply Chain balance; a refund puts it back, or not when the line is ticked Damaged (0693, 0694); the "Running low" card appears on POS Stock (0699) and shows items below their reorder level.

## 5. Screens to open once

- Sales reports (0686): by till and by cashier, the dates run in South African time.
- Cash-ups (0688): the latest 30 sessions, a closed session's reconciliation; findings for a sale with no payment record.
- Margin (0692): mostly "unknown" until costs exist; sell one costed item and one open item and look at `unit_cost` in the database.
- Attention banner (0683): make a session journal fail (for example remove an account code) and confirm the banner, "Post again", and the entry in Accounting's problem queue.
- Customer box (0701, 0702): type two letters, pick a customer, sell, open History; unlink; a typed name still works; a blocked customer shows the warning.

## 6. One database question I could not settle

Run after a test sale: `SELECT created_at, now() FROM pos_transactions ORDER BY created_at DESC LIMIT 3;`
It tells me whether `created_at` is stored in UTC or local time. Until I know, hour-by-hour sales grouping is not built.

## 7. What I could not check at all

- Card terminals, printers, scanners and cash drawers (OD-06, OD-14): none built.
- How the session journal posts exchanges and the borrowed VOUCHER leg (OD-05): unchecked, which is why Exchanges is off by default.
- Anything legal or tax: nothing here claims compliance. A receipt is a till slip (OD-13).
- Performance with real data volumes. Cash-ups, history and reports have limits (30 sessions, 50 rows, 366 days, 500 groups) but no load test.

## 8. Reporting back

For each failure send me the first error line and the test or screen name. I will fix in numbered patches as before, and add a regression test for every real bug.
