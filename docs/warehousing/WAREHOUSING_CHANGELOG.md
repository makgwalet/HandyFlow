# Warehousing changelog (from patch 0937)

Earlier history (patches up to 0727, migrations V599 to V637) is in the project documents and the migrations themselves.

## 0972 — Transfer orders between warehouses, with stock in transit (migration V1490, server only)
New tables `whse_transfer_orders` and `whse_transfer_lines`; no existing table changes. A transfer (numbered TRF00001, ...) moves one client's stock from one warehouse to a different one. It is DRAFT until dispatched; dispatching takes the stock out of the source locations (one TRANSFER ledger row out per line, good unallocated stock only) and the order is IN_TRANSIT, counted in neither warehouse. Each line is then received, in part or in full, at a location of the destination warehouse (one TRANSFER row in), or the missing remainder is sent back to a location of the source warehouse (one TRANSFER row in). When every line is settled the order is RECEIVED. Lot-tracked items keep their lot; serial-tracked items are refused. Nothing is written off here: a loss is an ordinary approved adjustment. Only a DRAFT can be cancelled. Every step is audited and the ledger stays append-only.
Endpoints under `/api/v1/warehousing/transfer-orders`: list, `in-transit`, get, create, `dispatch`, `lines/{id}/receive`, `lines/{id}/send-back`, `cancel`. Rights: DISPATCH (create, dispatch, cancel), RECEIVE (receive, send back), READ to view; MANAGE and ADMIN accepted for all. No new right. Not billed.
Checks: `WhseTransferRulesTest` 13 pass; 25 of 25 mutations caught; V1490 run twice on scratch Postgres, every constraint and every read query run there. Not run: Maven, Spring, the service against a real database, a request through the security chain. No screens yet.

## 0967 — Pallet count on the receive form (web only, no migration)
The receive form on an inbound shipment now has an optional "Pallets on this delivery" box. It appears only while the shipment has no count and no pallet charge, and only for people who may record one (RECEIVE, MANAGE, ADMIN). The receipt is saved first, then the count is sent. It never replaces an existing count. If the count call fails the receipt still stands and the Pallets field on the shipment still shows "Not recorded", where it can be entered again. No server change; the 0965 endpoint and its refusals apply as before.
Checks: 9 new web tests; 13 of 13 mutations caught; 33 files, 297 tests; tsc 38. Not run: a real browser.

## 0966 — Finer rights, slice 4 (migration V1488)
Four more warehouse rights, each accepted next to MANAGE and ADMIN: `WAREHOUSING_LOCATIONS` (create, change, deactivate, reactivate locations), `WAREHOUSING_FLOOR_MAP` (floor map layout and racking), `WAREHOUSING_REPLENISHMENT` (replenishment rules and sync) and `WAREHOUSING_ALERTS` (acknowledge, resolve, set levels). Read endpoints are unchanged. Deleting a location stays ADMIN only. V1488 grants the new rights only to roles that already hold MANAGE or ADMIN; read roles get nothing. Nobody loses anything they could do before. The web buttons follow the same lists in `whsePermissions.ts`.
**EXPORT was deliberately not built:** the warehouse has no data export to guard. If you want one, it needs a design first.
Checks: `WhseFinerRightsSlice4WiringTest` 6 pass; server mutations caught (two misses fixed by tightening the test); V1488 run twice on scratch Postgres; web 33 files; gating mutations all caught.
Not run: Maven/Spring tests, a request through the real security chain.

## 0965 — Pallets received (migration V1487)
Closes the gap noted in 0950: receiving did not record pallets, so a per-pallet price had nothing to count.
- **Count:** new optional `whse_inbound_shipments.pallets_received` (whole number 0 to 9999; database check), with who and when. `GET /inbound-shipments/{id}/pallets` (READ) and `PUT` (RECEIVE, MANAGE or ADMIN; body `{pallets}`). Audited as `WHSE_PALLETS_RECORDED` with the before and after counts. Refused on a cancelled shipment, and once a pallet charge has been written for the shipment (the count is part of what was charged, and charges never change).
- **New priced event `PALLET_RECEIVED`:** a price can be set for it like the other events (the web price dialog now offers "Per pallet received"). The nightly job writes one charge for a fully received shipment with received date D when the count is more than zero: quantity = pallets, at the price in force on D, once per shipment. The client still needs the activity billing switch on and a price; with either missing nothing is charged. A count recorded after the received day's accrual has run is not charged retroactively unless a back-fill is run for that day.
- V1487 replaces the two event checks (rates and charges) with named ones that include the new event; existing rows are untouched. Safe to run twice.
- **Web:** a "Pallets received" field on the inbound shipment screen (editable for people who can receive, read-only otherwise, after a charge, or when cancelled), and the new event in the price list and charge list. The invoice PDF charge list (0964) words it as "Pallets received".
- Nothing changes for any client unless its switch is on and a pallet price is set.
- Tests: `WhsePalletRulesTest` (6, incl. source and migration wiring) with 21 of 21 server mutations caught after four assertions were tightened; web `WhsePalletsField.test.tsx` (7) with 8 of 10 mutations caught and the other 2 equivalent; warehousing web tests 32 files, 281 tests. V1487 ran twice on scratch Postgres: the event checks accept `PALLET_RECEIVED` and refuse an unknown event on both tables, 0 and 9999 pallets are accepted, 10000 and minus 1 refused, and a charge row cannot be edited.
- Not run: Maven/Spring tests, the service against a real database, the nightly job itself, a real browser. Pallets are recorded by hand on the shipment; there is no pallet count on the receipt form or the ASN yet.

## 0964 — Activity charges on the invoice PDF (no migration)
- The invoice PDF now has a **Handling charges** table under the amounts when the invoice's handling fee is made of activity charges: date, work done, quantity, price and amount for each, then "Total of the charges above". Manual charges show their own description; the others use plain wording (Receipt of goods, Order shipped, Order lines picked, Units picked, Cartons packed).
- Amounts and prices print at the precision they were stored with (at least two decimals), so the rows add up exactly to the total. Nothing is recalculated.
- If the listed charges do not add up to the invoice's handling fee, a small note says both figures. Nothing is hidden or adjusted. Invoices with no activity charges look exactly as before; the old four-argument PDF method is kept.
- No endpoint changed shape: the invoice PDF endpoint now also reads the invoice's charges (the same read the 0952 charge list uses).
- Tests: `WhseInvoiceChargeRulesTest` (6, incl. source wiring), 11 of 11 mutations caught after one test was added; two PDF text tests added to `WhsePdfServiceInvoiceTest`. Not run: those two PDF tests and the rest of the Maven/Spring suite (the PDF library is not available in this workspace), a real PDF opened, the controller through Spring. The PDF service was only checked for syntax.

## 0963 — Activity billing screens (no migration, no server change)
- New client sub-tab **Activity Billing**: the on/off switch (needs a reason of 5 or more characters; shown only to ADMIN or TARIFF_MANAGE), the prices in force for the five events (with "coming" prices and a collapsed list of earlier ones), a list of events that have no price and so are never charged, and an "Add a price" dialog (starts today or later, up to 4 decimals, note up to 300 characters).
- Manual charges: "Add manual charge" shows only while the switch is on and only to ADMIN or BILLING_PREPARE. It previews the amount to two decimals; the server works out the real one. The charge list (newest 500) can be filtered to charges not yet on an invoice or already on one, with the two totals.
- Invoices: an invoice with a handling fee shows "Handling R… · see the charges", which opens the charges behind it (the 0952 endpoint) with their total.
- The checks in `activityBillingLogic.ts` only save a round trip; the server still decides and audits.
- Tests: `WhseActivityBilling.test.tsx` (15); 12 of 12 mutations caught. Warehousing web tests 30 files, 275 tests pass.
- Not built: the PDF charge list and a pallets-received event. Not run: a real browser, Maven/Spring tests.

## 0962 — Manual allocation screen (no migration, no server change)
- On an outbound order that is being picked, each line with nothing picked yet gets a "Choose stock" button for people holding ALLOCATE_MANUAL, MANAGE or ADMIN. It opens a dialog listing the positions first expiry first (location, lot, expiry, free quantity), starts from what the line holds now, and shows a running "chosen X of Y".
- Stock the server would refuse (not available, blocked or expired lot, too little shelf life, nothing free) is greyed with the reason and cannot be typed into. A reason of 5 to 300 characters is required and goes to the audit trail. When the server says the line cannot be changed (serial item, picking started), the dialog shows its reason and offers no save.
- The checks in `manualAllocationLogic.ts` only save a round trip; the server still decides. Quantities are compared in thousandths.
- Tests: `WhseManualAllocation.test.tsx` (11); 10 of 11 mutations caught, the other is equivalent (the total is rounded again at the comparison). Warehousing web tests 29 files, 260 tests pass; tsc stays at the 38-error baseline.
- Not run: a real browser, a real order allocated through the screen, Maven/Spring tests.

## 0953 — Manual allocation: choose which stock fills an order line (migration V1483)
- New right `WAREHOUSING_ALLOCATE_MANUAL`, accepted next to MANAGE and ADMIN. V1483 grants it to every role that holds MANAGE or ADMIN (they can already re-allocate an order's lots). Nothing is taken away; orders still allocate first-expiry-first-out when picking starts.
- `GET /api/v1/warehousing/outbound-orders/{id}/lines/{lineId}/allocation-options` (READ, MANAGE or ADMIN): every position of the line's item for its client in first-expiry-first-out order, with the quantity free to this line (what the line holds counts as free), the lot's expiry and blocked flag, and for each position the plain reason it cannot be chosen (`blockedBecause`). It also says whether the line can be changed now, and if not, why.
- `POST .../lines/{lineId}/manual-allocation` (ALLOCATE_MANUAL, MANAGE or ADMIN): body `{pieces:[{inventoryId, qty}], reason}`. Allowed only while the order is PICKING, the item is not serial tracked, nothing on the line is picked and no pick task of the order is in progress, done or short. The pieces must add up to exactly what the line ships; each position may appear once; stock automatic allocation would refuse is refused (not AVAILABLE, blocked lot, expired lot, less shelf life than the item requires, more than is free). A reason of 5 to 300 characters is required.
- What it does, in one transaction: gives back the line's old allocation and makes the new one through the inventory service (the one place allocation changes), writes the allocation rows, cancels the order's open pick tasks and builds them again from the allocations, and writes an audit entry `WHSE_MANUAL_ALLOCATION` with the reason and the before and after pieces.
- Tests: `WhseManualAllocationRulesTest` (11, incl. source wiring); 13 of 13 mutations caught. SQL of the new queries run on scratch Postgres against the real schema (empty data); V1483 applied twice.
- Not run: Maven/Spring tests, a request through the real security chain, a real order allocated by hand, a browser. The web screen came in 0962.

## 0952 — Activity rate cards, part 3: charges reach the invoice (no migration)
Owner decisions: replace the old estimate, take every unbilled charge up to the period end, and show a charge list per invoice.
- For a client whose switch is **on**, preparing an invoice takes every unbilled activity charge dated on or before the invoice's period end, sets the invoice's handling fee to their sum (two decimals), and links the charges to the invoice. The old header-time estimate is **not** used for that client (no double charging). For every other client nothing changes.
- A charge dated before the last invoice's end but written late (by a back-fill) is picked up by the next invoice, not lost.
- Linking refuses (and the invoice is not prepared) if another invoice took a charge at the same moment.
- Rejecting an invoice releases its charges, so the next invoice takes them. Approving does not touch them. The second-person approval and the ledger posting are unchanged.
- New `GET /billing-invoices/{id}/activity-charges` (READ): the charges behind an invoice's handling fee.
The web screens came in 0963. Not built: the PDF does not list the charges yet.
Checks: `WhseActivityRulesTest` now 20 tests (workspace harness; 10/10 mutations caught). The invoice link statements were run on scratch Postgres with real invoice rows: pick took the 10 Dec and 23 Dec charges and not the 24 Dec one; attach linked both; a second invoice could not take the same charge; the invoice list showed them and another tenant saw none; release gave both back; a figure still could not be changed. Not run: Maven, `WhseBillingApprovalTest` and the other Mockito tests (they build the service without the new optional field, so should be unaffected), an invoice prepared through Spring.

## 0951 — Activity rate cards, part 2: events become charges (no migration)
The nightly accrual job (and the 0945 back-fill) now also writes activity charges, for clients whose switch is on, right after storage accrual and in its own error handling, so a failure in one cannot stop the other.
What counts, for a day D: a fully received inbound shipment with received date D is one RECEIPT; a shipped order with shipped date D is one ORDER, plus ORDER_LINE (lines with something picked), UNIT_PICKED (units picked) and CARTON_PACKED (its packages). Each is priced at the client's price in force on D. No price, or a zero price, writes nothing. Partly received shipments and unshipped orders are not charged. A charge is written once per source event (the database refuses a second), so re-running a day writes nothing new.
Because a price cannot start in the past, an event on a day before a price started is never charged, even by a back-fill.
Part 3 (0952) puts them on the invoice.
Checks: `WhseActivityRulesTest` now 15 tests (workspace harness; 11/11 mutations caught for this part, including both the receipt and order switch filters). The service's queries were run on scratch Postgres: a shipped order with 3 lines (2 picked, 13 units) and 2 cartons returned 2 lines, 13 units and 2 cartons; a partial shipment, an unshipped order and a switched-off client's receipt were left out of the right sets; inserting twice wrote one row each time then none. Not run: Maven, the service inside Spring, the nightly job itself.

## 0950 — Activity rate cards, part 1: price list, switch, manual charges (V1482)
Owner decisions: events RECEIPT (per receipt), ORDER, ORDER_LINE, UNIT_PICKED, CARTON_PACKED and MANUAL; prices per client with start dates; charges accrue like storage and then go onto the invoice. **Pallets received are not an event**: receiving does not record pallets, so a per-pallet price would have nothing to count. It needs a pallets field on receiving first.
This patch adds the tables and the screens' API only. Nothing reaches an invoice yet.
- `whse_clients.activity_billing`, false for every client. No client is affected until someone switches it on (reason of at least 5 characters, audited).
- `whse_activity_rates`: a client's price per event, effective-dated, never edited or deleted (trigger). A new price is a new row starting today or later. No price is built in; an event with no price in force charges nothing.
- `whse_activity_accruals`: one row per charge with quantity, price and amount frozen (trigger; only the invoice link can change later). One row per source event (unique), so a re-run adds nothing. The amount must equal quantity x price to 4 decimals (database check).
- New endpoints: `GET /clients/{id}/activity-billing`, `POST /clients/{id}/activity-rates` and `PUT /clients/{id}/activity-billing` (ADMIN or TARIFF_MANAGE), `POST /clients/{id}/activity-charges` (ADMIN or BILLING_PREPARE; only while the client's switch is on), `GET /clients/{id}/activity-charges` (READ).
- Control note: these prices do **not** go through the storage-tariff second-person rule. Every invoice still needs a second person's approval, and every price, switch and charge is audited.
Still to come: accruing events (parts 2), putting the accruals on the invoice and releasing them on rejection (part 3), then the web screen.
Checks: `WhseActivityRulesTest` (9 tests, workspace harness; 10/10 mutations caught). V1482 applied twice on scratch Postgres. The database rules were tried by hand: duplicate start refused, MANUAL as a rate refused, price edit/delete refused, wrong amount refused, duplicate source refused, charge edit and delete refused. Not run: Maven, the service against a real database, a request through the security chain.

## 0949 — Web follows the slice 3 rights (no migration, no server change)
`whsePermissions.ts` gains `WHSE_ADJUST` (ADJUST, MANAGE, ADMIN) and `WHSE_INTEGRATIONS` (ADMIN, INTEGRATIONS). The Webhooks section now opens for ADMIN or INTEGRATIONS. The Adjust button on the stock list shows only to people the server lets adjust; before this it showed to everyone, including read-only users, and the server refused them. Approvals needed no change (the approve right is its own and was already followed). The reports need no change: the dashboard is open to everyone in the module and the server decides what each report returns.
Checks: 3 new rights tests; warehousing and navigation web tests 34 files, 293 tests; 3/3 mutations caught. tsc held at 38 errors (the same ones as before). Not run: a browser.

## 0948 — Finer rights, slice 3 (V1481)
New rights `WAREHOUSING_ADJUST` (direct stock adjust, stock status change, raise or cancel an adjustment request; approving or rejecting stays `ADJUST_APPROVE`, the threshold stays ADMIN), `WAREHOUSING_INTEGRATIONS` (all 10 webhook endpoints) and `WAREHOUSING_REPORTS` (the 6 operations reports, read only). Each is accepted next to the old rights, which keep working on the same endpoints.
The migration grants ADJUST to every role holding MANAGE or ADMIN, INTEGRATIONS to every role holding ADMIN, and REPORTS to every role holding READ, MANAGE or ADMIN, so nobody gains or loses anything today. It can be run twice.
The web followed in 0949. Not done: EXPORT, ALLOCATE_MANUAL and the split for locations, floor map, replenishment and alerts.
Checks: `WhseFinerRightsSlice3WiringTest` (6 tests, workspace harness; 11/11 mutations caught). V1481 run twice on scratch Postgres with read-only, manager and admin roles: read-only got REPORTS; manager got ADJUST and REPORTS; admin got all three. Not run: Maven, a request through the real security chain.

## 0947 — Lot trace CSV (web only, no server change)
A "Download CSV" button on the lot trace. The file is built in the browser from what the trace screen already shows: lot details and summary, then orders and customers, where the stock is now, and every movement. A warning line is written into the file when the history was cut short or the movements do not add up. Cells a spreadsheet could run as a formula (starting with = + - @) get a leading apostrophe; real negative numbers are left as numbers. It holds customer names and carrier tracking numbers, so it should be shared like any customer record.
Checks: `lotTraceCsv.test.ts` (5 tests) and one screen test; warehousing and navigation web tests 34 files, 290 tests; 4/4 mutations caught; tsc held at 38 errors. Not run: a browser download, opening the file in Excel.

## 0946 — Back-fill button (web only, no server change)
A "Make up missed days" button next to "Prepare invoice" on the client billing tab, shown only to ADMIN and BILLING_PREPARE (`WHSE_BILLING_PREPARE` in `whsePermissions.ts`; MANAGE does not see it, matching the server). It asks for a from and to day, calls the 0945 endpoint, and shows rows written and any failed days. The server still decides: a refusal is shown as is.
Checks: `WhseAccrualBackfill.test.tsx` (5 tests) and one rights test; warehousing and navigation web tests 33 files, 284 tests; 3/3 mutations caught; tsc held at 38 errors, none in these files. Not run: a browser.

## 0945 — Accrual back-fill (no migration)
New `POST /api/v1/warehousing/billing/accrual/backfill` with `{from, to}`. Rights: ADMIN or BILLING_PREPARE only. It runs the same per-day storage accrual the nightly job runs, for each finished day in the range (to = yesterday at the latest, at most 62 days, oldest first), and returns rows written per day and any day that failed. Days already accrued are left alone, so repeating a request writes nothing new. It never edits or deletes an accrual and never touches an invoice; late days show up as unbilled storage and go onto the client's next invoice. Closes finding W-11 (the nightly job re-checks only 3 nights).
The web button came in 0946.
Checks: `WhseAccrualBackfillTest` (8 tests, workspace harness; 5/5 mutations caught). Not run: Maven, the real accrual against a database, a request through the security chain.

## 0944 — Lot trace for recalls (no migration)
New read-only `GET /api/v1/warehousing/lots/{id}/trace` (READ right, tenant-filtered, 404 for a lot of another tenant). For one lot it returns the lot header, a summary (received, returned in, shipped, other changes, on hand now, allocated now), where the stock sits now, every order that held it (customer name, order status, shipped date, carrier, tracking, allocation status, quantity) and every stock movement, oldest first. Lists are cut at 2000 rows and `truncated` says so. `ledgerBalances` is false when the movements do not add up to what is on hand, and the screen warns.
Web: a Trace button on each row of All lots opens the trace.
Limits, plainly: it shows what the ledger and allocation records hold. Stock received before a lot was recorded, and orders shipped before lots were allocated, are not in it. It does not message customers or block anything.
Checks: `WhseLotTraceRulesTest` (7 tests, run on the workspace harness; 6/6 mutations caught after one test was added for SHIP). The four queries were run on a scratch Postgres with one lot, two movements, one position and one order and returned the expected rows. `WhseLotTrace.test.tsx` (5 tests) passes; warehousing and navigation web tests 32 files, 278 tests. Not run: Maven, a request through the real security chain.

## 0943 — Ledger safety tests (no behaviour change)
`WhseLedgerSafetyTest` (8 tests): the last unit can be promised only once; a released unit can be promised again but no more than was released; the database check `qty_allocated <= qty_on_hand` and the entity version are present; every allocation writes its allocation event; a Monday run covers Friday, Saturday and Sunday oldest first; the catch-up window is three nights; accrual quantity comes from the movement ledger. The scheduler's day list moved into a small static method `daysToCheck` (same days, same order) so it can be tested. 5 of 5 mutations caught. Shown by hand on a scratch PostgreSQL: with two writers holding the same version only one updates the row, and an update that ignores the version and over-allocates is refused by `chk_whse_inventory_nonneg`. Findings: (1) there is no recall trace (batch to every receipt, location, order and customer): blocking a lot lists only open orders; (2) the nightly accrual re-checks three nights only. Not run: Maven or Spring tests, two real transactions racing through Hibernate.

## 0942 — Web follows the new rights (no migration, no server change)
`whsePermissions.ts` holds the shared right lists. Tasks: claim, hand back and "Do it" show for PICK_PACK as well as MANAGE and ADMIN; cancel, ship-short and find-elsewhere and the put-away sync stay MANAGE and ADMIN. Rates: add a rate and set a minimum show for TARIFF_MANAGE as well as ADMIN. The Setup section opens for ADMIN, CONFIG or TARIFF_MANAGE. Tests: `whsePermissions.test.ts` (5) and one added to `WhseRatesTab.test.tsx`; 4 of 4 mutations caught; warehousing and navigation web tests 273 passed (31 files); tsc held at 38 errors (baseline). Not run: a browser, Maven.

## 0941 — Finer rights, slice 2 (V1480)
New rights `WAREHOUSING_PICK_PACK` (task claim, release, complete; line pick and order pack; packing), `WAREHOUSING_COUNT` (start, enter counts, submit), `WAREHOUSING_TARIFF_MANAGE` (draft tariffs and billing terms), `WAREHOUSING_CONFIG` (settings, warehouses, billable-day rules and holidays), each accepted next to the old rights. V1480 grants PICK_PACK and COUNT to every role holding MANAGE or ADMIN, and TARIFF_MANAGE and CONFIG to every role holding ADMIN. Ship, cancel, resolve-short, count approve, close and cancel, tariff approve and the approval switch are unchanged. Web not changed. Tests: `WhseFinerRightsSlice2WiringTest` (6 tests; 6 of 6 mutations caught after the test learned to read rights held in constants). V1480 applied twice on a scratch PostgreSQL with read-only, manage and admin roles. Not run: Maven or Spring tests, a request through the real security chain, the web.

## 0940 — Finer rights, slice 1 (V1479)
New rights `WAREHOUSING_RECEIVE`, `WAREHOUSING_DISPATCH`, `WAREHOUSING_BILLING_PREPARE`, accepted next to the old ones on receiving (receive, unexpected lines, close), dispatch (manifests, proof of delivery) and invoice generate. V1479 grants RECEIVE and DISPATCH to every role holding MANAGE or ADMIN and BILLING_PREPARE to every role holding ADMIN, so no one gains or loses access. Inspection release and invoice approval are unchanged. Web screens not changed (they still key on MANAGE and ADMIN). Tests: `WhseFinerRightsWiringTest` (7 tests, 4 of 4 mutations caught). V1479 applied twice on a scratch PostgreSQL with a read-only, a manage and an admin role: grants as described. Not run: Maven or Spring tests, a request through the real security chain, the web.

## 0939 — Documentation set (docs only)
`W_00` to `W_11`, generated references (220 endpoints, 48 tables, class map). Names of tables and classes checked against source. Not run: anything.

## 0938 — Portal isolation tests (tests and a comment only)
`WhsePortalIsolationTest`: no grant, grant for another client, another user's grant, scoped reads, client list. Corrected the stale comment on `WhsePortalAuthController`. Not run: Maven or Spring tests.

## 0937 — Audit (docs only)
`WAREHOUSING_AUDIT_2026-12-23.md`.
