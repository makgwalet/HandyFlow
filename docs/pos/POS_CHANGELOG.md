# POS — changelog

## 0655 — Phase 1A, first slice (1A-1 start, 1A-4)

Changes
- `PosStockItem` gets an optimistic-lock `version`. Two tills selling the last unit: the second commit now fails and the existing global handler answers 409 "reload and try again" instead of both deducting (audit F-03, for sales, refunds, voids and receipts alike).
- Migration `V1317` adds `pos_stock_items.version` and a unique partial index allowing one OPEN cash session per tenant (F-10). Re-runnable. If a tenant already has two OPEN sessions the index is skipped with a notice; nothing is closed automatically.
- `openCashSession` flushes at once, so losing the race returns "A cash session is already open" instead of a server error.
- `PosServiceCharacterisationTest` (10 tests, mocks only) records today's behaviour for session opening, cash sale without session, insufficient stock, stock deduction and movement, VAT added on top, client price used as sent (F-01) and non-cash sales not joining a session (F-05). The last two are named `today_…`; they change on purpose when those findings are fixed.

Not changed: API shape, screens, ledger posting, permissions.

Rollout note: a rejected sale caused by the lock is a 409. Retrying the same sale is safe today only because no row was written (the whole sale is one transaction); the screen does not retry automatically.

Checked: migration run twice, with a second open session, with a closed session, with another tenant, and with existing duplicates, on scratch PostgreSQL. Not checked here: Java compile and the new tests (run `mvn -pl platform test -Dtest=PosServiceCharacterisationTest`).

## 0656 — Phase 1A-2: input checks and optional price control (audit F-01)

Always on (rejects only values that cannot be a real sale, 422 with a plain message)
- payment method must be CASH, CARD, EFT, ACCOUNT, SPLIT or VOUCHER (the database already refused anything else, as a server error)
- quantity greater than zero; price zero or more; line and sale discount 0 to 100 percent

Off until a tenant turns it on (Settings, "Price and discount control"; migration `V1318`, default off for every tenant)
- a seller without `POS_MANAGE` or `POS_ADMIN` must sell catalogue items at the catalogue price (if the catalogue has one), cannot sell custom items, and cannot discount above the tenant's limit (default 0 percent), on lines or on the whole sale
- supervisors are exempt. Granular `POS_PRICE_OVERRIDE` is left for the permission phase; `POS_MANAGE` stands in for it now
- `PUT /pos/settings` accepts `enforcePriceControl` and `maxDiscountPctWithoutOverride`; `GET` returns them. Old callers that omit them change nothing

Not changed: refund pricing, VAT arithmetic, the price-inclusive question (OD-02), approvals. `processSale(tenant, user, name, req)` keeps its old meaning (override allowed); only the controller passes the real authority.

Tests: `PosSaleRulesTest` (pure, 10 tests) and 5 new service tests in `PosServiceCharacterisationTest`. Not run here (no Spring or Maven in the build workspace); migration run twice on scratch PostgreSQL.

Known limit: the check compares to the catalogue default price. A price list or promotion engine will replace that later (Phase 1B).

## 0657 — Phase 1A-3: safe retry and collision-free numbering (audit F-02)

- **Screen:** the sale and refund calls now send an `Idempotency-Key`. The platform's existing filter (already wired, opt-in per request) runs the sale once and replays the first answer for a double-click or a retry after a dropped connection. The key is kept when the connection drops with no answer, and when the server says the first request is still running (409 "already being processed"); it is renewed after any real answer, so a corrected sale is a new sale. Reuses `pages/fleet/idempotency.ts`; POS adds `posIdempotency.ts`.
- **Numbering:** sale and refund numbers come from a per-tenant counter (`pos_number_counters`, migration `V1319`, created on first use) advanced by one atomic statement inside the sale's transaction. Two simultaneous sales get consecutive numbers instead of one failing on the unique index. A rolled-back sale leaves no gap. The counter starts after the highest number already used, so existing numbers are not reused. Sale and refund numbers still share one sequence and the same `POS-000001` / `REF-000001` format.
- Effect to know: sales of one tenant now queue briefly on the counter row until the earlier sale commits (they already effectively did, through the unique index).

Checked: front-end tests 9 pass (4 new); type check clean for the POS folder; counter SQL run on scratch PostgreSQL (first use after existing 41 gives 42; second 43; a drifted-ahead maximum is respected; a second session waits for the first and gets the next number). Not run here: Java compile and the new Java test (`saleNumber_comesFromTheAtomicAllocator`).

Limits: the key protects only the client that sends it. Requests without the header behave as before. A replayed answer is whatever the first request returned, including a refusal, which is why the key is renewed after a refusal.

## 0658 — Phase 1A-5: accurate cash-up, behind a setting (audit F-05, F-09)

New tenant setting **Accurate cash-up** (Settings; migration `V1320`; **off by default**, so nothing changes until you turn it on). When on:
- **Card, EFT and non-cash split sales join the open cash session** when one is open. They never block a sale: with no open session they stay unattached as before. ACCOUNT and VOUCHER sales never join a session, because the session-close journal debits cash and an account sale brings no cash.
- **Expected cash** = cash on CASH sales (including sales since refunded) + the CASH legs of split sales − cash refunds attached to the session. Before: only CASH sales still COMPLETED, so a split sale's cash counted as 0, a partial cash refund was never deducted (false shortage), and a cash sale refunded by card vanished from expected cash.
- The Z-report's expected cash for an open session uses the same rule.

**What this changes for the ledger (read before turning on):** the session-close journal debits account 1010 for the session's sales total. With the setting on that total now includes card and EFT sales, so they start reaching the ledger at close (revenue and VAT output, balanced against 1010 as the clearing account the original code describes). Refund netting and cost of sales are still not posted (1A-10). Have the accountant confirm 1010 clearing and bank-reconciliation matching before enabling.

Limits kept on purpose: a refund of a SPLIT sale with method SPLIT does not count as cash out (choose CASH if cash was paid back); a refund made when no session is open is attached to no session; sales made before turning the setting on stay as they were.

Tests: `PosCashUpRulesTest` (3, pure); 6 new service tests (setting off keeps old behaviour; on joins card/EFT, never blocks, never attaches ACCOUNT; close uses the old or new expected cash). Not run here (no Maven). Migration run twice on scratch PostgreSQL.

## 0659 — Phase 1A-6 and 1A-7: sale discount, refunds and voids (audit F-07, F-08, F-23)

Always on; each fix corrects arithmetic or refuses an action that could only be a mistake. Sales and refunds without a sale discount are unchanged.

- **Sale discount and VAT (F-07).** `transactionDiscountPct` (API only; the till screen does not send it) came off the total but not off VAT, so VAT was charged on money never charged. The discount is now shared across lines by value and VAT is taken on what is left. Example: 2 x R100 with 10% off was R210.00, now R207.00 (VAT R27.00).
- **Refunds return what was paid (F-07).** Refund lines are priced from the sale lines, which do not carry the sale discount, so a full refund returned R230 on a R207 sale. A refund is now scaled by paid / sum of lines, and the refund that completes the return takes exactly what is left, so the pieces add up to the amount paid. Older sales with a sale discount refund correctly too.
- **Refund lines point at their sale line (F-23).** `pos_transaction_items.original_item_id` (migration `V1321`). Custom items can no longer be refunded past the quantity sold. Refund lines made before this stay unlinked and match as before.
- **Void (F-08).** Puts back only what has not already been refunded, so a partly refunded sale no longer overstates stock. A refund cannot be voided (it put the stock back a second time), and a fully refunded sale cannot be voided. Message text: "A refund cannot be voided", "A fully refunded sale cannot be voided".

Not changed: void after the session closed is still not reversed in the ledger, and a void does not net cash (1A-7 follow-up with 1A-10). Reason codes and `POS_REFUND` come with 1A-8.

Tests: `PosRefundRulesTest` (7, pure) and `PosRefundVoidServiceTest` (8, service with in-memory repositories). Not run here (no Maven). Migration run twice on scratch PostgreSQL.

## 0660 — Phase 1A-8 and 1A-9: refund authority and limit, reason codes, audit trail (audit F-12, F-13)

**Refund authority (F-12).** `POST /pos/transactions/{id}/refund` now accepts `POS_MANAGE` **or** `POS_REFUND` (before: `POS_MANAGE` only; `POS_REFUND` existed and was never checked). Nobody loses access. A user given only `POS_REFUND` can now refund without getting stock and purchasing rights. Void is unchanged (`POS_ADMIN`).

**Refund limit (off by default; migration `V1322`).** Settings, "Refunds above a limit need a manager": a user with `POS_REFUND` but not `POS_MANAGE`/`POS_ADMIN` is stopped above the limit; the whole refund is refused and nothing is saved. Managers are not limited.

**Reason code.** Optional `reasonCode` on the refund request (FAULTY, WRONG_ITEM, CHANGED_MIND, PRICE_ERROR, DUPLICATE_SALE, OTHER); an unknown code is refused; the free-text reason is still required. The refund dialog gets a "Reason type" list. The code is kept in the audit record, not on the refund row.

**Audit trail (F-13), through the platform's existing audit facade (no new table).** Recorded in the same transaction as the action, so an action that cannot be recorded does not happen: `POS_SALE` (number, total, method, line count, sale discount, session), `POS_PRICE_OVERRIDE` (when price control is on and a supervisor sold outside it), `POS_REFUND`, `POS_VOID`, `POS_SESSION_OPENED`, `POS_SESSION_CLOSED` (expected, counted, variance). Item type `POS_TRANSACTION` or `POS_CASH_SESSION`. The module may now depend on `audittrail` (`package-info`).

Cost to know: one extra row per sale.

Not done: a screen for reading these records inside POS (the platform's audit views show them), "cannot refund your own sale" and approval chains (decision OD-09; needs the approvals integration), granular `POS_PRICE_OVERRIDE`, receipt reprint log.

Tests: 2 more rule tests and 8 more service tests (limit off/on/manager, reason code, audit rows for sale, refund, void, override). Existing tests got an audit mock. Not run here (no Maven). Front end: type check clean, POS tests pass. Migration run twice on scratch PostgreSQL.

## 0661 — Phase 1A-10: session-close journal (audit F-06)

**Always on (no money moves differently):**
- **A journal that cannot be built is no longer lost.** When an account is missing from the chart of accounts, the failure goes into Accounting's posting-problems queue (with the session number and the missing code) instead of a log line only.
- **Post again.** `POST /pos/cash-sessions/{id}/repost-journal` (`POS_MANAGE`; closed sessions only) builds and posts the session's journal again, for example after the missing account is added. One journal per session, so repeating is safe. Recorded in the audit trail as `POS_JOURNAL_REPOSTED`.
- **Account codes per tenant.** Settings, "Ledger posting": cash and card takings (default 1010), sales revenue (4000), VAT output (2100). The defaults are the codes used before, so nothing changes until a tenant edits them.

**Off by default (migration `V1323`, setting "Take refunds off the posted sales"):**
- The journal is net of refunds attached to the session. Refunds of every method now join the open session (before: cash refunds only); all of them are netted, and only CASH ones reduce expected cash. If a session's refunds exceed its sales, the difference is posted the other way round (debit revenue and VAT, credit the takings account) instead of nothing.

**Not done, on purpose:**
- Cost of sales and inventory: depends on who owns stock (decision OD-01) and on cost method review (F-22).
- Voids and refunds made after the session closed are not reversed (they belong to a later session or none). A reversal for these needs a decision on which date and which period to use; open item for the accountant.
- Card and EFT settlement against a bank or clearing account: the "takings" account is still one account.
- Account sales (no cash) are not posted at all; they need Invoicing (OD-10).

Tests: `PosLedgerRulesTest` (5, pure) and `PosLedgerServiceTest` (7: default codes, tenant codes, missing account kept in the queue, netting, reversal, netting off, only closed sessions). Not run here (no Maven). Migration run twice on scratch PostgreSQL. Front end type check clean.

## 0662 — Phase 1A-11: isolation and permission tests; two lookups hardened

- **Hardened:** applying a stock adjustment and listing an adjustment's lines looked up each stock item by id alone. They were safe in practice (the lines were validated for the tenant when created) but are now tenant-scoped too, so a bad row could never reach another tenant's stock.
- `PosTenantIsolationTest`: (1) a source scan that fails if POS code calls an unscoped repository lookup (`findById`, `deleteById`, `findAll()` and similar); (2) a check that every repository method takes a tenant or is on a short named list of by-parent and by-session lookups, so a new unscoped method fails until someone reviews it; (3) eleven service methods that take an id from the caller (transaction, receipt, void, refund, close session, Z-report, repost journal, update stock item, stock movements, apply adjustment, receive stock) answer "not found" for another tenant's id and write nothing.
- `PosControllerPermissionsTest`: the permission each of the 27 routes needs, written out. The table was checked against the route generator (27 of 27 match). A change to who may do what now fails the test until the table is edited with a reason.

Not run here (no Maven). Not covered: HTTP-level tests with real security filters and a real database (they need the Spring test setup; listed for Phase 1B), and the module-entitlement switch (a platform setting).

## 0663 — Phase 1B-1 design: stock through Supply Chain

Documents only. `POS_STOCK_FACADE_DESIGN.md` records what the code shows about both stock systems (including that Warehousing is a 3PL and not a third own-stock system), the `StockFacade` and `PosStockPort` design, the per-tenant `stock_source` switch (default unchanged), the cut-over and reconciliation steps, seven open points and a five-patch plan. Needs OD-01 before any code.

## 0664 — Phase 1B-1a: stock port (no behaviour change)

Sale, refund and void no longer touch the POS stock tables directly. They call `PosStockPort`, whose only implementation, `LegacyPosStock`, is the old code moved unchanged (same checks, same movement types, same wording, same low-stock edge trigger). `PosService` builds the port on first use from the two repositories it already had, so its constructor and the existing tests are untouched. Adds `LegacyPosStockTest`. No migration, no setting, no screen change. Stock list, adjustments and purchase orders still use the repositories directly; they move when a Supply Chain implementation exists.

Checked: the two new classes compile and behave as described against hand-written stand-ins (short stock refused with the same message, sale movement and low-stock trigger, refund and void movements, open and untracked items ignored). `PosService` and the new JUnit test were **not** compiled or run here; run `mvn -pl platform test -Dtest='Pos*Test'`.

## 0665 — Phase 1B: stored receipt and reprint log (off by default)

New tenant setting `store_receipts` (V1324, default off, toggle in POS Settings under "Receipts"). With it **off** nothing changes: receipts are built fresh on each request and nothing is written.

With it **on**: the first receipt request for a transaction is stored in the new `pos_receipts` table (one row per transaction, unique per tenant); later requests return that stored copy, with a "REPRINT n" line added to the HTML, and bump a print count. The store-or-bump is one SQL statement (insert, on conflict update), so two simultaneous requests cannot both count as the first. Each issue and reprint writes an audit-trail row (`POS_RECEIPT_ISSUED`, `POS_RECEIPT_REPRINT`) with the transaction number and print count. If the copy cannot be serialised, the receipt is still returned fresh and a warning is logged.

`GET /pos/transactions/{id}/receipt` is unchanged for callers (same permission `POS_READ`, same response). The service method is no longer read-only, which is needed to write when the setting is on. This is a till slip copy, not a tax invoice: the numbering and content question (OD-13) is untouched, and no tax claim is made.

Checked: V1324 run twice on scratch Postgres; the store-or-bump statement returns the first snapshot with count 1 then 2 (also with a null user); `PosReceiptRules` run against hand-written cases; POS front-end type check clean and its 4 tests pass. Not compiled or run here: `PosService`, `PosReceiptRulesTest`. There is no Java test for the stored-receipt path itself, only for the pure rules; add a service test or try it by hand: turn the setting on, open one sale's receipt twice, see "REPRINT 1" and the two audit rows.

## 0666 — Phase 1B: `POS_VOID` permission

A narrower permission for voiding a sale (V1325). `POST /pos/transactions/{id}/void` now accepts `POS_ADMIN` **or** `POS_VOID`, so every existing role keeps its access. The migration adds `POS_VOID` to the permission catalogue with its metadata (module `pos`, sensitivity FINANCIAL) and grants it to each company's ADMIN role only, as was done for the other POS permissions; no other role receives it. A company that wants a supervisor to void without administrator rights can now grant just this one.

Not done here, and still open: approval before a void or refund (maker-checker) and policy limits by role; those wait for OD-09. Starting-role templates for POS are not created.

Checked: V1325 run twice on scratch Postgres (one permission row, one grant per ADMIN role, no duplicates); the catalogue row matches the pattern `AuthorityCatalogueCoverageTest` reads and the metadata rule (a migration at V590 or above that names `module_key`). `PosControllerPermissionsTest`'s table now expects `POS_ADMIN,POS_VOID` for the void route. Not compiled or run: the Java tests.

## 0667 — Phase 1B-1b: Supply Chain `StockFacade` (nothing calls it yet)

Answers recorded first: OD-01 yes, OD-08 refuse by default, S-1 one default store location, S-6 keep POS stock tables read-only (see `POS_OPEN_DECISIONS.md`).

Adds, in Supply Chain, a public `StockFacade` with `InsufficientStockException`, and its implementation:
- `storeLocation`: the default STORE location, else the oldest active STORE, else creates "Main store" once (insert-if-absent, so two requests cannot both create it). If a location named "Main store" exists but is not an active store, it says so instead of guessing.
- `availability`: on hand and average cost per item.
- `issueForSale`: merges lines per item, locks rows in item order, checks **all** lines before writing, refuses with the full list of shortages unless `allowNegative`, writes one `SALE` movement per item at the weighted-average cost, and returns what it took. A replay with the same sale id writes nothing and returns the earlier result.
- `returnToStock`: for refund or void; puts stock back as `RETURN_IN` at the original sale's cost (current average if unknown); `DAMAGED` also writes a `WASTE` row so net stock is unchanged; a replay writes nothing.

V1326 adds a unique index on `sc_stock_movements` for POS references only (`POS_SALE`, `POS_REFUND`, `POS_VOID`), so a replay is impossible even if the check is bypassed. Goods receipts and other movements are not affected. "Available" for a sale means on hand; quantity reserved against purchase orders is not subtracted.

Not done: POS does not call the facade, no setting exists, no tenant is switched, S-2 (recognising a service item) is open. `pos` has not been given a dependency on `supplychain` yet; that comes with 1B-1c.

Checked: V1326 run twice on scratch Postgres; a duplicate POS sale reference is rejected, a refund reference with the same id is accepted, repeated goods receipts are still allowed. The facade's logic was run against hand-written in-memory stand-ins for the entities and repositories (9 cases: main store created once; short lines refused together with nothing written; merged lines sold once at the right cost; replay writes nothing; negative when allowed; refund returned once; damaged return nets to zero with one waste row; availability; zero quantity refused). Not compiled or run here against the real classes: `StockFacadeImpl`, the repository queries, `StockLinesTest`, `StockFacadeImplTest`. Run `mvn -pl platform test -Dtest='StockLinesTest,StockFacadeImplTest,ArchitectureVerificationTest'`.

## 0668 — Phase 1B-1c: Supply Chain stock behind the port (nobody is switched)

- **`SupplyChainStock`**: the second implementation of `PosStockPort`, built on the 0667 `StockFacade`. `PosService` picks it per tenant when `pos_settings.stock_source` is `SUPPLYCHAIN`; otherwise it uses POS's own stock exactly as before. `stock_source` defaults to `POS` (V1327) and is a database-checked value. The settings screen cannot change it; only the cut-over (1B-1d) will.
- **`allow_negative_stock`** (V1327, default off, toggle under "Stock" in POS Settings): applies once a tenant is on Supply Chain stock. Off means a sale that would take stock below zero is refused with the same wording as today; on means the sale goes through and stock goes negative.
- **S-2 answered with a default, please confirm or change:** catalogue items of type PRODUCT or CONSUMABLE (and items with no type, which the catalogue treats as PRODUCT) are stock. SERVICE, LABOUR, SUBSCRIPTION, PACKAGE, RENTAL and OTHER are not, and neither are open items or items the catalogue does not know. Consequence to plan for: a product that has **no stock record** counts as zero on hand, so after a switch it cannot be sold while negative stock is refused. Under POS's own stock, an item with no stock row sells untracked. The 1B-1d pre-check will list such products.
- **Port change:** refund and void now hand all their lines to the port in **one call** (Supply Chain's replay protection is per document and item, so two lines for the same item must be merged first). The refund call also passes the original sale so a return is costed at the sale's cost. POS's own implementation does the same per-line work as before.
- `pos` now depends on `supplychain` (module declaration); `supplychain` does not depend on `pos`, so there is no cycle.
- Movement rows written for POS carry the user id but no user name (`created_by_name` stays empty).

Checked: V1327 run twice on scratch Postgres; default row reads `POS`/false; a value outside POS/SUPPLYCHAIN is rejected. `SupplyChainStock` and the changed `LegacyPosStock` were compiled and run against hand-written stand-ins (6 cases: services, open and unknown items never reach Supply Chain; short stock refused with today's wording; lines passed through; no stock record means zero; negative allowed passes; refund is one call and a service-only void makes none). POS front-end type check clean, its 4 tests pass. **Not compiled or run here:** `PosService` (its stock calls changed), `SupplyChainStockTest`, the updated `LegacyPosStockTest`, and the Spring wiring of the optional `StockFacade` field. Run `mvn -pl platform test -Dtest='Pos*Test,SupplyChainStockTest,StockFacadeImplTest,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'` and start the app.

## 0669 — Phase 1B-1d: stock cut-over tools (nothing runs by itself)

Four administrator-only routes (`POS_ADMIN`, new `PosStockCutoverController`, see `POS_API_CONTRACT.md`):

1. **Report** (read only): blocking findings and a per-item table of POS quantity, Supply Chain quantity and difference. Blocking: open cash session, draft stock adjustments, open POS purchase orders, negative POS balances, items with stock that are no longer in the catalogue, items with stock whose type is not stock, and any difference between POS and Supply Chain for an item that has a POS balance. Untracked items are ignored; an item with nothing in POS is not compared.
2. **Copy balances**: writes one `OPENING` movement per item into the tenant's store location (created as "Main store" if none), at POS's cost price, copying reorder level and quantity where Supply Chain has none. Repeating it writes nothing more (a second unique index, V1328, enforces one opening per item). If Supply Chain already holds stock for an item, nothing is written for it and it is counted as a conflict for a person to decide. Refused while an item-level finding exists (negative, missing, non-stock).
3. **Switch**: locks the tenant's POS stock rows, re-runs the report, and only if nothing blocks sets `stock_source` to `SUPPLYCHAIN`. Audited as `POS_STOCK_SOURCE_CHANGED`. Do it while the shop is closed; a sale that had already started on POS stock in the same instant could still be missed.
4. **Revert**: back to POS stock, allowed only while no POS sale, refund or void has moved Supply Chain stock; audited the same way.

After a switch POS's own stock tables are kept and not written to by sales (S-6); POS stock screens, adjustments and purchase orders still read and write them. **Those screens are not yet pointed at Supply Chain (that is 1B-1e)**, so until then, for a switched tenant they show the old POS numbers. Do not switch a real tenant before 1B-1e unless you accept that.

Known gaps: the report does not list catalogue products that have no POS stock row (they sold untracked before; after a switch they count as zero on hand unless negative stock is allowed). Movements carry no user name.

Checked: V1328 run twice on scratch Postgres; a second `POS_MIGRATION` opening for the same item is rejected. Rules run against hand-written cases (8 cases, all pass); facade opening-balance logic run against in-memory stand-ins (7 cases: no location created by the read, applied/conflict split, existing stock untouched, repeat writes nothing, POS movement detection, zero refused). **Not compiled or run here:** `PosStockCutoverService`, the controller, repository queries, and the new Java tests (`PosStockCutoverRulesTest`, `PosStockCutoverServiceTest`, `PosStockCutoverControllerPermissionsTest`, two more in `StockFacadeImplTest`). Run `mvn -pl platform test -Dtest='Pos*Test,StockFacadeImplTest,SupplyChainStockTest,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`.

## 0670 — Phase 1B-1e: POS stock screens, refusals and the cut-over panel

For a tenant whose `stock_source` is `SUPPLYCHAIN` (nobody is switched by this patch):

- **Reads come from Supply Chain**: stock list (newest first, paged in memory), low-stock list, barcode lookup, movement history and the dashboard counts. New read-only `StockFacade.stockAt`, `stockOf` and `movements`. Movement history now returns a `StockMovementResponse` with the same field names as before in both modes.
- **Retired writes are refused** with "Stock for this business is kept in Supply Chain…": create and update stock item, create and apply adjustment, create and receive purchase order. Reading old adjustments and purchase orders still works. Pending purchase orders show 0 in the summary.
- **Settings**: `stockSource` is returned (read only). New cut-over panel in POS Settings: Check readiness, Copy balances, Switch (disabled until nothing blocks, with a confirmation), and Go back to POS stock for a switched tenant.
- Differences a user may notice: reserved quantity is always 0, and the low-stock rule is Supply Chain's (a reorder point is set and on hand is at or below it).
- Unchanged for tenants on POS stock: every code path is the same as in 0669.

Known gaps: the POS page still shows its create, adjust and purchase-order buttons for a switched tenant (they now return the refusal message); the stock list is paged in memory, fine for a shop but not for very large catalogues. S-2 (which catalogue types count as stock) still needs your confirmation before a real switch.

Checked: new facade reads run against in-memory stand-ins (4 cases, pass). Front end: `tsc` clean for `pages/pos`; 8 POS tests pass (4 new for the panel: blocking findings keep Switch off, confirm then switch and reload, declined confirm calls nothing, refusal message shown). **Not compiled or run here:** the `PosService` changes, `PosSwitchedStockServiceTest` (6 tests), two new `StockFacadeImplTest` cases, and the existing `PosTenantIsolationTest` against the changed movements return type. Run `mvn -pl platform test -Dtest='Pos*Test,StockFacadeImplTest,SupplyChainStockTest,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`. Before a real switch: trial it on a test tenant with the shop closed, sell, refund and void once, and compare the Supply Chain numbers.

## 0671 — Phase 1B-2 design: tills and per-till sessions (design only)

New `docs/pos/POS_TILLS_DESIGN.md`: tills as named counters, `till_id` on sessions, a `multi_till` setting (off by default), till chosen by an `X-Pos-Till` header, a single session resolver, the index swap, API, rules, three-patch plan (1B-2a data and admin, 1B-2b session resolution, 1B-2c screens) and five open points with defaults (P-1..P-5). Locations and device records are left out on purpose (S-1, OD-14). No code, migration or behaviour changed. Nothing was run.

## 0672 — Phase 1B-2a: tills, data and admin (sales unchanged)

- **V1329** (re-runnable): table `pos_tills` (unique code per tenant), `pos_cash_sessions.till_id` (empty for every existing session) with a foreign key, a unique open-session-per-till index (no row can match it yet), and `pos_settings.multi_till` (default false). The existing one-open-session-per-tenant index is **not** touched; its swap moves to 1B-2b where it is needed.
- **Code**: `PosTill`, `PosTillRepository`, `PosTillRules` (code, name, on/off/retire rules, session use rule), `PosTillService` (create, update, multi-till switch, audited as `POS_TILL_CREATED`, `POS_TILL_UPDATED`, `POS_MULTI_TILL_CHANGED`), `PosTillController` (see `POS_API_CONTRACT.md`), `PosSettings.multiTill` with read-only `multiTill` in the settings response.
- **No behaviour change**: nothing reads `till_id` or `multi_till` in a sale, refund, void or close. Turning the setting on now only records it; sales still use today's single-session lookup until 1B-2b. There is no screen for tills yet (1B-2c), so only API callers can reach it.

Checked: V1329 run twice on scratch Postgres; a duplicate till code and a second open session on one till are both rejected; existing sessions with no till are unaffected. `PosTillRules` compiled and run alone (12 cases pass). Front end: type check clean. **Not compiled or run here:** the entity, repositories, `PosTillService`, the controller, the settings changes, and the new tests (`PosTillRulesTest`, `PosTillServiceTest`, `PosTillControllerPermissionsTest`). Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`.

## 0673 — Phase 1B-2b: sessions per till (only when several tills are on)

- **One resolver.** `PosService.resolveOpenSession(tenant, till)` is now the only place that finds the open session. With `multi_till` off it is today's tenant-wide lookup. With it on, it is the open session on the till named in the `X-Pos-Till` header. `PosSessionLookupGuardTest` reads the source and fails if another direct lookup is added.
- **Open**: with tills on, a till is required, must belong to the tenant and be active; one open session per till; the session is stamped with the till. With tills off the header is ignored and `till_id` stays empty.
- **Sale and refund** use the resolver. A cash sale with no till, or on a till with no open session, is refused with a clear message; card/EFT and refunds still never block. A till's session is used by the person who opened it or by a manager (POS_MANAGE or POS_ADMIN); refunds and closing are not restricted this way (as today).
- **V1330** (re-runnable): the per-tenant one-open-session index is replaced by one that covers only sessions with no till, created first and the old one dropped after. Tenants without tills keep the same protection. If a tenant already has two open sessions with no till, the migration leaves both indexes alone and says so.
- The stock cut-over's "open cash session" finding now counts all open sessions (it would have failed with two open).
- `CashSessionResponse` gains `tillId` and `tillName`.

Checked: V1329 then V1330 run twice on scratch Postgres with the old index in place: indexes end as `..._no_till` and `..._per_till` only; two tills can be open at once; a second open session on one till is rejected; a second no-till open session is rejected; with a tenant already holding two no-till open sessions the migration leaves things as they were. Front end type check clean, POS tests pass. **Not compiled or run here:** all the `PosService` changes, the controller, the new tests (`PosMultiTillSessionTest`, 8 cases, and `PosSessionLookupGuardTest`) and the two edited cut-over tests. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`. Because this touches every sale path, also sell, refund and close once with tills off before anything else.

## 0674 — Phase 1B-2c: till screens, and a correction to the settings screens from 0665–0670

**A fault in my earlier front-end work, found while doing this.** `PosSettingsPanel.tsx` (the scaffold that carried the Receipts toggle in 0665, the Stock toggle in 0668 and the cut-over panel in 0670) was **never mounted anywhere**: the POS page uses its own inline settings dialog that shows only the four cash-variance fields. So none of those controls could be reached from the screen. The cut-over panel also read the sign-in token from `localStorage`, but the app keeps it in its auth store, so its calls would have been refused. Fixed here:

- The page's settings dialog now also shows the **selling rules** (price control, accurate cash-up, refund limit, net refunds in ledger, keep receipts, allow selling below zero), the **stock source and cut-over panel**, and the **tills panel** (new `PosSettingsMore`). They save through the dialog's existing Save button.
- The cut-over panel now uses the app's API client (carries the sign-in). Its tests were changed to match.
- `PosSettingsPanel.tsx` is deleted (unmounted, wrong sign-in assumption). Ledger account codes were only in that scaffold and are **not** in the dialog yet; the server keeps its defaults (1010, 4000, 2100) and the API still accepts changes.

**Tills (1B-2c):**
- The page asks which till a counter is ("Which till is this?") when several tills are on and this browser has none chosen, remembers it per browser, shows "Till: name  Change" above the session banner, and shows the till name on the session.
- The till is sent as `X-Pos-Till` on the current-session lookup, open session, sell and refund calls, only when several tills are on. The session query is keyed by till, so changing till loads that till's session.
- Tills panel (POS_ADMIN): add, retire or bring back a till, and the several-tills switch, with the server's refusal messages shown.
- With several tills off nothing is sent and nothing is shown; the page behaves as before.

Checked: type check clean for `pages/pos`; 11 front-end tests pass (new `posTill` tests, cut-over panel tests moved to the API client). **Not checked:** nothing was opened in a browser. The page and dialog changes need a look by you: open POS Settings and confirm the new sections show; with a test tenant, turn on several tills, pick a till, open a session, sell for cash, change till. Server-side items from 0672 and 0673 still need your Maven run.

## 0675 — Phase 1B-3 design: payment records (design only)

New `docs/pos/POS_PAYMENTS_DESIGN.md`: one payment record per tender written in the sale's own transaction, refund records tied to the original payment, a small lifecycle, a `record_payments` setting (off by default), pure rules, three-patch plan (1B-3a data, 1B-3b sale/refund/void, 1B-3c screens) and five open points with defaults (P-1..P-5). Card terminal calls (OD-06), account sales (OD-10), vouchers (OD-11), settlement reconciliation and ledger posting per tender (OD-05) are left out on purpose. No code, migration or behaviour changed. Nothing was run.

## 0676 — Phase 1B-3a: payment record table, rules and setting (nothing writes or reads them yet)

- **V1331** (re-runnable): `pos_payments` (direction, method, amount, tendered, provider, reference, status, link to the original payment, session and till), checks on direction, method, status and amount > 0, a unique index on a provider's own reference (not on typed MANUAL references, which can repeat by mistake), and `pos_settings.record_payments` (default false).
- Method labels allowed in the table are the five a sale already accepts (CASH, CARD, EFT, ACCOUNT, VOUCHER), so a payment record can never be the reason a sale fails. ACCOUNT and VOUCHER stay labels until OD-10 and OD-11. A refund row without an original payment is allowed only for MANUAL (sales made before records existed).
- `PosPayment` (rows are inserted, never edited, except `reverse()` for a void), `PosPaymentRepository`, `PosPaymentRules` (legs of a sale, sum check in cents, change, refundable amount, refund method rule, reference-reuse flag), `PosSettings.recordPayments` with a read-only `recordPayments` in the settings response and an optional field in the update request.
- **Left out on purpose:** a screen toggle (it would switch on a setting that does nothing until 1B-3b) and any use of the setting by a sale.
- Known behaviour to be aware of: legs are rounded to cents one by one, so a sale whose split lines have sub-cent amounts would not add up to its total; the rule reports it (it does not refuse), and 1B-3b will write an audit note rather than fail the sale.

Checked: V1331 run twice on scratch Postgres; a typed reference may repeat, a provider reference may not, zero amount, unknown method and a provider refund with no original are rejected. `PosPaymentRules` compiled and run alone (11 cases pass). **Not compiled or run here:** the entity, repository, settings changes and `PosPaymentRulesTest`. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`.

## 0677 — Phase 1B-3b: sales, refunds and voids keep payment records (only when `record_payments` is on)

With the setting **off (the default) nothing changes**: the new code is not reached and the only extra work is one read of the setting.

With it on:
- **Sale**: one `CONFIRMED` row per tender, in the sale's own transaction (card/EFT with their typed reference, cash with the amount applied and the amount tendered). A leg that cannot be stored (unknown method, amount of zero) is left out and an audit note `POS_PAYMENT_NOTE` is written; so is a reused reference and tenders that do not add up. **A sale is never refused because of its payment record.**
- **Refund**: a refund is paid back against the original payments made by the same method, in order, never beyond what is left of each; any rest is one row with no original payment. A split sale refunded without choosing a method goes back across how each leg was paid. A refund by a method the sale was not paid by is refused unless the user has manager rights, and only for sales that have records (older sales are not held to it).
- **Void**: the sale's payment rows become `REVERSED`; this runs whenever rows exist, whatever the setting is now.
- **Read**: `GET /pos/transactions/{id}/payments` (POS_READ), tenant-checked.
- Cash-up, split JSON and the session journal still read the old columns, so a payment-record fault cannot change a cash-up.

Known gaps: no screen toggle or display yet (1B-3c). The refund method rule refuses STORE_CREDIT for a sale with records unless a manager does it. Refund rows for methods outside CASH, CARD, EFT, ACCOUNT, VOUCHER are not written. A refund taken from a different method than the original is stored with no link to an original payment.

Checked: the new rule functions (`recordable`, `storedRef`, `allocateRefund` including the split-without-method case) compiled and run alone (all cases pass). **Not compiled or run here:** the `PosService` changes, the controller route, the repository queries, `PosPaymentRecordingTest` (12 cases) and the extra rule tests; the permission-table test was updated for the new route. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest,AuthorityCatalogueCoverageTest'`. Because this touches the sale, refund and void methods, sell, refund and void once with the setting **off** before turning it on for a test tenant (there is no toggle until 1B-3c, so a test tenant needs the setting changed with a database update).

## 0678 — Phase 1B-3c: payment records on screen

- **Settings**: a checkbox "Keep a payment record for each cash, card and EFT payment" with the selling rules (it saves with the dialog's Save button). It starts with the next sale; earlier sales are not changed.
- **Receipt**: when records are kept, the receipt shows one line per tender ("Paid by CARD (AUTH-1)", "Refunded to CARD", "— reversed"). Sales with no records show nothing extra. The page reads the setting once and refreshes it after Save.
- New `PosPaymentsList` with 3 tests.

**Left out on purpose: payments in the Z-report.** Looking at `getZReport` for this patch, I found that the report totals by **time range for the whole business** (opening to closing time of the session), not by the session's own sales, and card/EFT sales with no session are only attached when accurate cash-up is on. With several tills on, a till's Z-report therefore includes the other tills' sales made in the same hours, and a card sale cannot be attributed to a till at all. Adding payments to it would build on that. **Recommended next fix (1B-2d):** with several tills on, attach every sale to the till's open session, and make the Z-report read its own session's sales. Until then, **do not turn on several tills for a business that relies on the Z-report per till.** The cash-up itself (expected cash, variance) is per session and is not affected.

Checked: type check clean for `pages/pos`; 14 front-end tests pass (3 new). Not opened in a browser: open POS Settings and confirm the new checkbox; with a test tenant, turn it on, sell by card, open the receipt and confirm the line.

## 0679 — Phase 1B-2d: a till's Z-report is its own (several tills only)

Corrects a gap in 0673 found while preparing 0678 (see that entry).

- **Attach**: with several tills on, every sale (card, EFT, split, whatever the method) and every refund joins the till's open session, not only cash ones. With no open session on that till, card and EFT sales still go through unattached; cash still needs a session. With several tills off, nothing changes.
- **Z-report**: a session that belongs to a till reports only the sales and refunds attached to it: totals, VAT and discount, count, refunds, payment-method breakdown and top items. A session with no till keeps the old time-range report exactly.
- Side effect to know about: because card sales now join the till's session, the session totals and the sales journal posted when it closes include them. For a business that was not on tills they never did (audit F-05); for tills this is the intended behaviour. Expected **cash** is unchanged (cash only unless accurate cash-up is on).
- Four new queries on `PosTransactionRepository` (by session), no migration.

Checked: type check unaffected (back-end only). **Not compiled or run here:** the repository queries (including the JPQL), the `PosService` changes, `PosZReportScopeTest` (2 cases) and 2 new cases in `PosMultiTillSessionTest`. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`; the new JPQL is only proven when the app starts, so start it and open one Z-report of each kind.

## 0680 — Phase 1B-4 design: ledger status and needs-attention (replaces the planned outbox; design only)

New `docs/pos/POS_POSTING_STATUS_DESIGN.md`. After re-reading the code I recommend **against** the general outbox planned in `POS_ENGINE_ARCHITECTURE.md`: stock has to stay in the sale's transaction (a sale below zero stock is refused, OD-08), and the ledger already has idempotency by key, a failure queue and a repost button. What is actually missing is that a failed session post can end up only in the log (G-1), and that POS cannot list sessions that never reached the ledger (G-2). The design adds a `journal_status` on the cash session, records every failure in Accounting's queue, and adds a needs-attention list and banner. Three-patch plan (1B-4a, 1B-4b, 1B-4c) and four open points with defaults (P-1..P-4). Please say if you want the outbox anyway (P-1). No code, migration or behaviour changed. Nothing was run.

## 0681 — Phase 1B-4a: the session remembers how its journal went; no failed post is only in the log

- **V1332** (re-runnable): `pos_cash_sessions.journal_status` (`NOT_DUE`, `POSTED`, `SKIPPED`, `FAILED`, or empty), `journal_error` (500 characters), `journal_attempted_at`, a check on the four values and a partial index on failed sessions. Sessions closed before this keep an empty status; nothing is guessed for them.
- **`postSessionSalesJournal`** now records the outcome on the session in the same transaction as the close or the repost: nothing to post is `NOT_DUE`; a tenant without Accounting is `SKIPPED`; posted (or already posted under the same key) is `POSTED`; a missing account, or any exception, is `FAILED` with the reason.
- **G-1 closed.** An exception **before** the hand-over to Accounting (account lookup, building the entry) used to be only in the log; it is now also recorded in Accounting's posting-problems queue under the same key. A failure **inside** `postOnceOrRecord` is not queued a second time (Accounting keeps its own). If queuing itself fails, that is logged and the close still succeeds. A later successful repost clears the error.
- Closing a till never blocks on the ledger: unchanged.
- `CashSessionResponse` gains `journalStatus` and `journalError`.
- `PosPostingRules` holds the outcomes (pure, tested).

Checked: V1332 run twice on scratch Postgres; old rows stay NULL, an unknown status is rejected, FAILED is accepted. `PosPostingRules` compiled and run alone. **Not compiled or run here:** the `PosService` change, the entity fields, `PosPostingRulesTest` and 8 new cases in `PosLedgerServiceTest` (posted, not due, missing account queued once, error before hand-over queued, error inside Accounting not queued twice, queue failure survives, skipped, later success clears failure; the skipped case mocks the billing `Seams` class). Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`. Close and re-post one test session and check the status in the database.

## 0682 — Phase 1B-4b: needs-attention list for managers

- New route `GET /api/v1/pos/attention` (**POS_MANAGE**): closed cash sessions whose sales journal failed the last time it was tried, newest first, at most 50. Each item is the usual `CashSessionResponse`, so it carries `journalStatus` and `journalError`. The repost route is unchanged (`POST /cash-sessions/{id}/repost-journal`, POS_MANAGE).
- Read-only; changes nothing and posts nothing. Old sessions with an empty status never appear. The list is empty for a business whose posts all worked.
- `PosCashSessionRepository.findJournalFailed` (uses the partial index from V1332); `PosService.sessionsNeedingAttention` also drops any row that is not FAILED.
- `PosControllerPermissionsTest` has a new row for the route.

**Not compiled or run here** (owner's Maven): the repository query, service method, controller, and 2 new cases in `PosLedgerServiceTest`. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`. Next, 1B-4c: manager banner and dialog on the POS page with "Post again".

## 0683 — Phase 1B-4c: manager banner for sessions that did not reach the ledger

- New `PosAttentionBanner` at the top of the POS page. It reads `GET /pos/attention`; when the list is empty, or the server refuses (no POS_MANAGE), it shows nothing. Otherwise it says how many closed sessions were not posted, and "Review" lists each with its reason and a "Post again" button (`POST /cash-sessions/{id}/repost-journal`). The list refreshes after a post and on the page's Refresh button.
- No setting, no new server code; behaviour for people without POS_MANAGE is unchanged.
- Front-end checks run: 5 new vitest cases (text, hidden when empty, hidden on 403, review and post again, server message shown on failure); all 19 POS front-end tests pass; `tsc` clean for `pages/pos`. **Not done:** nothing opened in a browser, and the page has not been run against a real failed session.
- Phase 1B-4 is complete (0680 design, 0681 status, 0682 list, 0683 banner).

## 0684 — Phase 2 design (docs only)

- `POS_PHASE2_DESIGN.md`: Phase 2 split into six slices (2A sales by till and cashier, 2B cash movements, 2C blind count and variance approval, 2D returns and exchanges with disposition, 2E margin, 2F reconciliation view), each off by default or read-only, none posting to the ledger.
- Finding: sale lines do not store unit cost, so a margin report needs a cost snapshot on new lines; old lines will show "unknown".
- Defaults P2-1..P2-4 apply unless you object. No code, no migration, nothing run.

## 0685 — Phase 2A: sales by till and cashier (server)

- New route `GET /api/v1/pos/reports/sales-by` (**POS_READ**) with `from`, `to` and `groupBy` = `TILL` or `CASHIER`. Read-only, no migration, no setting.
- Counting: sales are real sales (not refund rows) with status COMPLETED or REFUNDED, so a sale that was later refunded still counts as a sale; refunds are the refund rows; voided sales are left out. Net is sales less refunds, with VAT netted the same way. A refund counts against the till or cashier that processed it, in the period it was processed. This is the same basis the session ledger journal uses.
- Till comes from the sale's cash session; sales with no till show as "No till". Cashier comes from the name on the sale; none recorded shows as "Not recorded".
- Days run in South African time and the response says so. At most 366 days and 500 groups per request; bad input is refused with a plain message.
- **Hour grouping was not built.** The transaction timestamp column is a plain timestamp; before bucketing sales into hours I want to confirm on a real database which zone it holds. Please run: `SELECT created_at, now() FROM pos_transactions ORDER BY created_at DESC LIMIT 3;` right after making a test sale, and tell me whether `created_at` looks like UTC or SA time.
- Code: four JPQL queries in `PosTransactionRepository` (one left-joins the session to reach the till), `PosService.salesBy`, `PosSalesByRules` (pure), `SalesByResponse`, one controller route, a permission-table row.

**Checked here:** `PosSalesByRules` compiled and run alone (15 checks). **Not compiled or run:** the JPQL (the join and the grouping are the likeliest thing to need a fix), the service, the controller, `PosSalesByRulesTest` and `PosSalesByServiceTest`. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`, then call the route once for each grouping on a business with a few test sales and refunds and compare with the Z-report. Next, 2A-ui: a report screen.

## 0686 — Phase 2A-ui: "Sales reports" screen

- New section **Sales reports** under Point of sale (shown to people with POS_READ), with `PosSalesReport`: from and to dates (default last 7 days), Till or Cashier, a table of sales, refunds, net and net VAT per line with a totals row, and a note that days are in South African time. Empty periods say so; server messages (for example the 366-day limit) are shown; a reversed or over-long range is caught before asking.
- `posSalesReport.ts` holds the date helpers; "today" is the local day, not UTC.
- Uses only the route from 0685. No server change, no setting.
- **Run:** 7 helper and screen tests plus the existing POS and navigation tests (70 in all) pass; `tsc` is clean for `pages/pos` and `moduleSections`. **Not done:** nothing opened in a browser; the screen has not been run against the real route (which itself is unrun, see 0685). Hour grouping still waits on the `created_at` check in 0685.

## 0687 — Phase 2F: session reconciliation (server)

- New route `GET /api/v1/pos/cash-sessions/{id}/reconciliation` (**POS_READ**, same as the Z-report). Read-only; no migration, no setting.
- It lays one session out for checking: opening float, expected cash, counted cash and variance; sales, refunds and net; by tender (from payment records) what was paid in, paid back and the net, to match against card and EFT statements; the ledger status from 0681; and plain **findings**.
- Two things the Z-report cannot show: **expected cash worked out again now** against what was stored at cash-up (a sale or refund changed after cashing up shows as a finding; the stored figure is never rewritten), and, when payment records are kept, how many sales have **no payment record** or **records that do not add up** to the sale total.
- Findings say what differs and never why. A clean session has none; a skipped or unknown ledger status is not a finding.
- Basis: sales are those attached to the session (the same basis as the ledger journal), not a time range. Sales made before records were switched on show as "no payment record" by design.
- Code: `ReconciliationResponse`, `PosReconciliationRules` (pure), `PosService.reconciliation`, one query in `PosPaymentRepository`, two in `PosTransactionRepository`, a permission-table row.

**Checked here:** `PosReconciliationRules` compiled and run alone (11 checks). **Not compiled or run:** the three JPQL queries (the `NOT EXISTS` and the correlated sum are the likeliest to need a fix), the service, the controller, `PosReconciliationRulesTest`, `PosReconciliationServiceTest`. Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`, then call the route for a closed session with a known variance, and for one where a sale was voided after cash-up. Next, 2F-ui: a Reconcile view reachable from each session.

## 0688 — Phase 2F-ui: "Cash-ups" screen

- New section **Cash-ups** under Point of sale (POS_READ). Left: the 30 most recent cash sessions, each marked with its cash difference or "not posted" when the ledger post failed. Right: the session you pick, laid out from the 0687 route: findings (or "Nothing to flag"), cash, sales, by tender (or a note on how to switch payment records on), and the ledger status ("Not known" for sessions closed before 0681; it is never guessed).
- This is the first place in the POS screens where past sessions can be listed; before this only the open session and the Z-report were reachable.
- No server change, no setting. Read-only.
- **Run:** 7 new tests; all POS and navigation tests (77) pass; `tsc` clean for `pages/pos` and `moduleSections`. **Not done:** nothing opened in a browser, and the screen has not met the real route (0687 is unrun). Only the latest 30 sessions are listed; paging is not built.

## 0689 — Phase 2B: cash drops, paid-outs and paid-ins (server)

- **V1333** (re-runnable): table `pos_cash_movements` (insert-only; type DROP, PAID_OUT or PAID_IN; amount above zero; a PAID_OUT must carry a reason, enforced by the database too; an optional client key that is unique per session so a double tap records once) and `pos_settings.cash_movements`, default **off**.
- New routes: `POST /pos/cash-sessions/{id}/movements` (**POS_SELL**) and `GET /pos/cash-sessions/{id}/movements` (**POS_READ**). The POST is refused unless the business has turned the setting on. Open sessions only.
- **Expected cash now includes movements:** drops and paid-outs come off, paid-ins go on. Cash-up, the Z-report of an open session and the reconciliation view all use the same figure. When no movement exists the figure is unchanged. A session already closed keeps what was stored.
- A drop or paid-out is refused when the drawer (opening float plus expected cash) would end up below zero. No amount limits are set by me (OD-07).
- Recorded in POS only; **nothing is posted to the ledger** (waits on OD-05). Entries are never edited or deleted; a mistake is put right with an opposite entry. Every entry is audited with who made it.
- **Default I chose, say if you want otherwise:** drops and paid-outs are both POS_SELL, so any cashier can record them; a paid-out needs a reason. If paid-outs should need a manager, that is an approval rule and belongs with OD-09.
- Not yet: any screen or switch in POS settings for this (2B-ui); the setting can only be turned on through the settings API until then.
- Code: `PosCashMovement`, `PosCashMovementRepository`, `PosCashMovementRules` (pure), `PosService.recordCashMovement` / `getCashMovements`, two DTOs, two routes with permission-table rows, `cashMovements` in the settings request and response.

**Checked here:** V1333 ran twice on scratch Postgres; the type, zero-amount, paid-out-reason (missing and blank) and duplicate-key checks all behaved as intended; the setting defaults to false. `PosCashMovementRules` compiled and ran alone (9 checks). **Not compiled or run:** the entity, repository query, service changes (including the change to expected cash), controller, and the new tests `PosCashMovementRulesTest` and `PosCashMovementServiceTest` (9 cases, including a close that shows movements coming off expected cash). Run `mvn -pl platform test -Dtest='Pos*Test,ArchitectureVerificationTest'`. Because expected cash changed, also close one test session with the setting off and check the variance is the same as before.

## 0690 — Phase 2B-ui: cash in / out

- POS Settings gains a checkbox, **Let cashiers record cash drops, paid-outs and paid-ins** (off by default; it is saved with the rest of the settings and applies at once).
- With it on and a session open, the session strip on the POS page shows a **Cash in / out** button next to Cash Up. It opens a dialog: kind (Drop to safe, Paid out, Paid in), amount, a note (required for a paid-out), Save, and the list of what has been recorded on this session with who did it. Entries cannot be edited here or anywhere.
- Each entry carries a key that is kept until it saves, so pressing Save twice, or retrying after a lost connection, records it once. Server refusals (such as "not that much cash in the drawer") are shown as written.
- With the setting off nothing changes on the page.
- **Run:** 9 new tests (helpers and dialog); all POS and navigation tests (86) pass; `tsc` clean. **Not done:** nothing opened in a browser, and the screen has not met the real routes (0689 is unrun). The session strip's "expected" figures are not shown on the page, so after saving only the open-session query is refreshed.
- Phase 2B is complete once 0689 is run. Remaining Phase 2: 2E margin report, 2D returns and exchanges with disposition, 2C blind count and variance approval.

## 0691 — Phase 2E: margin report (server)

- **V1334** (re-runnable): `pos_transaction_items.unit_cost` (nullable). Every sale line made from now on keeps what one unit cost at that moment: the POS stock item's cost price (tracked items), or Supply Chain's average cost for a business whose stock is kept there. **Unknown stays empty:** older lines, open items, services, untracked items, and a cost of zero (which means "not set") are never given a cost. Looking up costs can never stop a sale; if it fails, the lines are simply unknown and a warning is logged.
- A refund line copies the cost of the sale line it returns, so a return takes back both the revenue and the cost.
- New route `GET /api/v1/pos/reports/margin?from&to` (**POS_MANAGE**, not POS_READ: it shows what items cost, which a cashier should not see). Margin per item, ex-VAT, sales less returns. Margin and percentage are worked out **only on lines whose cost was known**; revenue on lines with no cost is shown as `unknownCostRevenue` and is never counted as pure margin. Open items are grouped by the name typed at the till. At most 366 days and 500 items; days in South African time.
- **Know the limits:** (1) cost is the cost when sold, so a business that has never set costs sees mostly "unknown"; (2) a transaction-level discount (the loyalty-style one on the whole sale) is not in line totals, so margin is slightly overstated on sales that used it; (3) the figure is not the ledger's cost of sales, which POS does not post (OD-05).
- Code: `PosMarginRules` (pure), two JPQL queries in `PosTransactionItemRepository`, `unitCosts` on `PosStockPort` (default empty) with both implementations, `PosService.margin`, `MarginResponse`, one route with a permission-table row.

**Checked here:** V1334 ran twice on scratch Postgres and holds a 4-decimal cost; `PosMarginRules` compiled and ran alone (10 checks). **Not compiled or run:** the entity change, the two JPQL queries (the entity join and the conditional sums are the likeliest to need a fix), the port and both implementations, the sale and refund wiring in `PosService`, the controller, and the new tests (`PosMarginRulesTest`, `PosMarginCostTest`, `PosMarginServiceTest`). The sale and refund wiring has no test of its own: sell one costed item and one open item on a test business, and check `unit_cost` in the database. Run `mvn -pl platform test -Dtest='Pos*Test,StockFacadeImplTest,SupplyChainStockTest,ArchitectureVerificationTest'`. Next, 2E-ui: a Margin report screen for managers.

## 0692 — Phase 2E-ui: "Margin" screen

- New section **Margin** under Point of sale, shown only to people with POS_MANAGE (the route needs it too). From and to dates (default last 7 days); a table per item of quantity, revenue (ex-VAT), cost, margin, margin % and "cost unknown" revenue, with a totals row. An item whose cost was never known shows a dash for margin %, never 0%. A short note says what share of the revenue is left out of the margin because its cost was unknown, and that a whole-sale discount is not in the figures.
- Uses only the route from 0691. No server change, no setting.
- **Run:** 7 new tests; all POS and navigation tests (93) pass; `tsc` clean. **Not done:** nothing opened in a browser, and the screen has not met the real route (0691 is unrun). Expect "mostly unknown" until items have costs set and new sales have been made.
- Remaining Phase 2: 2D returns and exchanges with disposition, 2C blind count and variance approval. Both lean on your decisions (OD-09 for who approves; the variance threshold is yours to set).

## 0693 — Phase 2D: what happens to returned goods (server, without approvals)

- **V1335** (re-runnable): `pos_transaction_items.disposition` (empty, `RESELLABLE` or `DAMAGED`, checked by the database). Only refund lines carry it; refunds made before this stay empty (they all went back on the shelf).
- A refund line may now say `disposition`. **No value means RESELLABLE and behaves exactly as before.** `DAMAGED` still refunds the customer but the item never becomes sellable stock again: in POS's own stock nothing is put back; in Supply Chain it is received and written off in one step, so the trail shows both movements and on-hand is unchanged. An unknown value is refused before anything is written. The same item cannot be both resellable and damaged in one refund (Supply Chain keeps one return per item per refund); refund them separately. Open items are not held to this.
- A void after a damaged refund puts back only what was never returned, so a damaged unit is not restocked by the void.
- Refund audit now records how many lines were damaged.
- **Not built, on purpose:** (1) approvals: who may mark goods damaged or approve a refund waits on OD-09, so today anyone who may refund may choose DAMAGED (audited); (2) **exchanges**: an exchange is still a refund followed by a new sale; a linked exchange flow with one net payment is not built; (3) a "supplier return" disposition: Supply Chain has only resellable and damaged today, and I will not invent more.
- Code: `PosDispositionRules` (pure), `disposition` on `RefundLine` (old two-argument form kept), `PosStockPort.returnForRefund` overload with a default that leaves damaged lines out, the Supply Chain override, the `PosService` refund path.

**Checked here:** V1335 ran twice on scratch Postgres; the old row stays empty, both values are accepted, an unknown value is rejected. `PosDispositionRules` compiled and ran alone (6 checks). **Not compiled or run:** the entity change, the `PosService` refund change, the port overload and Supply Chain override, and the new tests (`PosDispositionRulesTest`, `PosDispositionRefundTest` with 5 cases, and 3 more in `SupplyChainStockTest`). Run `mvn -pl platform test -Dtest='Pos*Test,SupplyChainStockTest,ArchitectureVerificationTest'`. Then refund one item with no disposition (must be unchanged), and one as DAMAGED, and check on-hand and the refund line. Next, 2D-ui: a "Damaged" choice per line in the refund dialog.

## 0694 — Phase 2D-ui: "Damaged" tick in the refund dialog

- Each line in the refund dialog has a **Damaged** tick. A ticked line is sent with `disposition: DAMAGED`; the refund still goes back to the customer but the item is not put back on the shelf. A short note appears when any ticked line is returning something. The dialog's help text now says so.
- With nothing ticked, the request is exactly what it was before (the new field is left out, not sent empty); this is covered by a test.
- `posRefund.ts` builds the lines and counts damaged ones. The refund dialog sits in the large `PosPage.tsx`, which has no test of its own, so the dialog itself was only type-checked. No server change.
- **Run:** 6 new tests; all POS and navigation tests (98) pass; `tsc` clean. **Not done:** nothing opened in a browser, and 0693 is unrun. Check by refunding one item normally and one ticked as Damaged.
- Remaining Phase 2: **2C** blind count and variance approval (needs your threshold and your answer on OD-09), and linked **exchanges** (a design question I have not opened yet).

## 0695 — Linked exchanges: design only

- New `docs/pos/POS_EXCHANGES_DESIGN.md`. An exchange would reuse today's refund and sale code in one transaction, joined by one nullable `exchange_id`, and settle by the difference through a non-cash "exchange credit" so the drawer only moves by the net amount.
- Three slices (server, reconciliation, screen) and five points for you (X-1..X-5). No code, no migration, no setting. No threshold or day limit chosen by me (OD-07).
- Nothing was run; this is a document.

## 0696 — Phase 2D exchanges, server (X1), setting off by default

- New `POST /pos/transactions/{id}/exchange` (POS_SELL and POS_MANAGE or POS_REFUND). One call reuses `processRefund` (as STORE_CREDIT) and `processSale` (SPLIT: a VOUCHER leg for the returned amount plus the difference by CASH, CARD or EFT) and links both rows with a new `pos_transactions.exchange_id` (V1336, nullable; old rows empty). New setting `pos_settings.exchanges`, default false, in the settings response and update request.
- Pure rules in `PosExchangeRules`. `processRefund` gained a package-private overload with a `viaExchange` flag that skips only the "refund the way it was paid" check; the public methods behave as before.
- **Refused:** setting off, sale on account, exchanging a refund, a cheaper exchange (needs a part-cash, part-credit refund; not built), a missing or invalid method, cash that does not cover the difference.
- **Run here:** `PosExchangeRules` harness (15 checks, all pass); V1336 twice on scratch Postgres (old row empty, setting false). **Not run:** `PosService.processExchange`, the controller, `PosExchangeServiceTest` (9 cases), `PosExchangeRulesTest`, the permission table row, anything on a real database. All need your Maven.
- **Known gaps:** no screen yet and no settings checkbox (X3); the journal posting of an exchange is unchecked (OD-05); I did not confirm the platform's idempotency header covers the new route.

## 0697 — Phase 2D exchanges, screen (X3)

- With the **Exchanges** setting on (new checkbox in POS settings), the refund dialog shows "Exchange for the items in the cart". Ticking it turns the dialog into an exchange: the cart is the new items, the returned lines and Damaged ticks work as in a refund, and the dialog shows about what goes out, about what comes back, and whether it is even or the customer pays (method, cash handed over or reference). The button stays grey with a plain reason when the cart is empty, the reason is missing, the new items cost less, or the cash does not cover the difference. On success the cart is cleared. The screen sends the idempotency header.
- Amounts on screen are estimates; the server prices both sides and has the last word (sale-wide discounts can make the estimate differ by a few cents).
- `posExchange.ts` holds the maths and the request body. **Run:** 6 new tests; all POS and navigation tests (104) pass; `tsc` clean. **Not run:** the dialog itself has no test (it lives in `PosPage.tsx`) and nothing was opened in a browser; 0696 is unrun, so the screen has never met the real route.
- **Check by hand:** turn the setting on; sell an item; put a dearer item in the cart; open Refund on the sale, tick the exchange box, pay the difference; confirm two linked rows, one new payment for the difference only, and that the drawer moved by that amount only.

## 0698 — Phase 3 purchase suggestions: design only

- New `POS_PURCHASE_SUGGESTIONS_DESIGN.md`. Supply Chain already recommends what to reorder and can raise a draft requisition, so POS builds no engine: a read-only "Running low" card on the Stock screen reads that endpoint, hidden unless the stock source is Supply Chain, the person has a Supply Chain read permission and the plan includes it. No server change, migration, permission or setting. Points PS-1..PS-3 for you.
- Nothing was run; this is a document.

## 0699 — Phase 3 purchase suggestions: the "Running low" card

- New read-only card at the top of POS Stock (`PosRunningLow.tsx`, helpers in `posRunningLow.ts`). It reads Supply Chain's existing `GET /api/v1/supply-chain/replenishment` and shows up to 10 items, most urgent first: on hand, days of cover, suggested quantity, status, with a link to Supply Chain's Replenishment tab and a "N more" note. It writes nothing and shows no prices.
- It is drawn only when the shop's stock source is Supply Chain; it is not even requested otherwise. If the person lacks Supply Chain permission, the plan has no Supply Chain, or there is nothing to reorder, it stays out of sight. The stock source now also comes from the settings read the page already makes for its flags.
- No server change, migration, permission or setting. **Run:** 8 new tests; all POS and navigation tests (112) pass; `tsc` clean. **Not run:** the card inside the real page, and nothing was opened in a browser.
- **Check by hand:** with the stock source on Supply Chain and an item below its reorder level, open POS Stock and confirm the card, the order, and that the link opens Replenishment; then try a user with no Supply Chain permission and confirm no card and no error.

## 0700 — Phase 3 customer link and history: design only

- New `POS_CUSTOMER_LINK_DESIGN.md`: C1 pick a CRM customer at the till (needs one new read-only CRM facade method and POS allowed to depend on CRM), C3 blocked-customer warning, C2 purchase history from POS's own data. Never links old typed-name sales by guessing. No credit, account sales or loyalty (OD-10, OD-11). Points CL-1..CL-4 for you.
- Nothing was run; this is a document.

## 0701 — Phase 3 customer link (C1) with the blocked warning (C3)

- **CRM:** one new read-only facade method `CrmFacade.searchActiveCustomers` (name, email or phone prefix, at most 10, text under two characters returns nothing, LIKE wildcards removed) and its repository query. **POS:** now allowed to depend on `crm` (package-info); `GET /pos/customers/search` (POS_SELL); `processSale` refuses an unknown `customerId` and fills a blank name from CRM. An exchange keeps the original sale's customer without that check (a package-private flag), so a customer removed from CRM since cannot block an exchange.
- **Screen:** the customer box suggests CRM customers from two characters (waits a quarter of a second); choosing one links the sale, editing the name afterwards drops the link, and a typed name with no pick is sent exactly as before. A blocked customer shows a warning and can still be chosen (OD-10). The link is cleared after each sale.
- No migration, no setting, no new permission. Old typed-name sales are never linked by guessing.
- **Run:** wildcard-stripping regex checked in Java; 13 new front-end tests (121 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** the JPQL `searchActive` query, `CrmFacadeImplSearchTest` (3), `PosCustomerLinkServiceTest` (6), the permission-table row, and `ArchitectureVerificationTest` for the new POS-to-CRM dependency. Nothing opened in a browser.
- **Likeliest to need a fix:** the JPQL (`LOWER(...) LIKE CONCAT(LOWER(:text), '%')`) and the module dependency check.
- **Not built:** C2 purchase history, a "link these old sales" tool, creating a customer from the till.

## 0702 — Phase 3 customer link: purchase history (C2)

- `GET /pos/customers/{id}/purchases` (POS_READ): sales and refunds newest first, with totals over everything (count, total, refunds, net, last purchase), a short item summary per row, 20 per page (at most 50). Voided sales are left out. POS's own records only; nothing is read from CRM and nothing is written. Three new queries in `PosTransactionRepository`, pure rules in `PosCustomerHistoryRules`.
- Screen: a **History** button beside Unlink under the customer box opens a panel with the totals line and the rows (refunds shown as money back), Newer and Older buttons, and a plain message when the person may not see it or there is nothing yet.
- No migration (the existing `customer_id` index is used; a composite index is worth adding only if a real database shows it slow), no setting, no permission.
- **Access:** POS_READ, as proposed in CL-2. A cashier with only POS_SELL can pick a customer but will see the panel's "could not be loaded" message. Say if you want it manager-only.
- **Run:** `PosCustomerHistoryRules` harness (10 checks pass); 9 new front-end tests (130 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** the three JPQL queries, `PosCustomerHistoryServiceTest` (2), `PosCustomerHistoryRulesTest` (5), the permission-table row. Nothing opened in a browser.
- **Known limits:** the item summary reads each row's lines separately (up to 50 small reads per page); sales made before a customer was picked are not in the history; exchanges appear as the refund and the new sale.

## 0703 — Acceptance runbook and the decision list (docs only)

- New `POS_ACCEPTANCE_RUNBOOK.md`: the one ordered list of what to run and look at after applying 0654 to 0702 — the Maven command, the likeliest failures, the first-run "nothing should have changed" check, each setting to switch on in turn with what to see, the stock switch, the screens, one database question, and what I could not check at all.
- `POS_OPEN_DECISIONS.md` gains a table of the decisions still waiting on you, in the order they unblock work, with my recommendation and what happens without an answer.
- Nothing was run; these are documents. No code, migration or setting changed.

## 0704 — Stock buttons for tenants on Supply Chain stock

- Once a tenant's stock source is Supply Chain, the POS Stock tab no longer shows "Add Stock Item" and the Purchase Orders tab no longer shows "New Purchase Order"; a short note points to Supply Chain instead. The server already refused both with a message, so the buttons only led to an error. Tenants on POS's own stock see no change.
- `PosStockManagedNote.tsx` with 2 tests; all POS and navigation tests (132) pass; `tsc` clean. The two button swaps sit in `PosPage.tsx`, which has no test, and nothing was opened in a browser. No server change.

## 0705 — The owner's decisions of 2026-12-17: recorded and mapped (docs only)

- `POS_OPEN_DECISIONS.md` now records every answer (OD-07/09, 02, 11, 10, 05, 13, 06/14, 15, 16, 12, 17, S-2 and the accepted defaults) and what is still open (Q1 to Q4).
- New `POS_DECISIONS_IMPLEMENTATION_MAP.md`: what each decision changes, what exists, the slices, the order, and four things the answers did not foresee: the stock-count variance rule needs a new Supply Chain stock count (none exists) and so my earlier till-cash 2C is not answered; VAT-inclusive by default needs existing tenants to stay as they are until switched; the payment capability in OD-12 does not exist in this repo; and a session closed but never attempted for posting is not visible to anyone, which I propose to close first.
- Nothing was run; these are documents. No code, migration or setting changed.

## 0706 — Ledger check: which takings reached the ledger (OD-16, R1)

- New read-only report `GET /pos/reports/ledger-reconciliation?from&to` (**POS_MANAGE**; at most 366 days; days in South African time). It groups sales and refunds by the shift they belong to and by how that shift's journal went: in the ledger, nothing to post, skipped (no Accounting), shift still open, **failed**, **closed but never attempted**, and **not in any shift**. Each bucket is also split by payment method, and each shift lists its posting key and, if it failed, the reason.
- It posts nothing and changes nothing. A row pointing at a shift that cannot be read, or at another business's shift, is counted as "not in any shift", never as posted; an unknown journal status is counted as "never attempted".
- Screen: **Ledger check** under POS (POS_MANAGE). The headline never says "all fine"; at best it says POS has no record of takings missing.
- **What it cannot show, and says so on the screen:** POS holds no invoice references for sales; it cannot look a journal up in Accounting (no lookup is offered to POS), so "in the ledger" means POS recorded a successful post; suspected duplicates outside POS's own posting key are for the accountant; accounting periods are not known to POS, so only sale days are shown.
- **Run:** `PosLedgerReconRules` harness (all checks pass); 7 new front-end tests (140 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** the two JPQL queries, `PosLedgerReconServiceTest` (4), `PosLedgerReconRulesTest` (7) and the permission-table row.
- **Choice you can overrule:** POS_MANAGE rather than POS_READ, because it shows takings by shift and failure reasons.
- Next: R2 (accountant-approved catch-up) comes after the per-tender journal; the next slice is C1, refusing card numbers in references.

## 0707 — Card numbers are refused in payment references (C1, OD-06/14)

- A sale whose payment reference, or any split leg's reference, holds a run of 13 to 19 digits (single spaces or dashes allowed between them) is refused with "That reference looks like a card number…". This also covers exchanges, which sell through the same check. The message never repeats the number.
- The till shows the same warning under the reference box as the cashier types, in the sale and in the exchange form. The server check is the one that counts.
- It tests the shape only. It does not check a card scheme or the check digit, so a mistyped card number is refused too, and a bank reference of 13 to 19 digits is refused as well. Longer or shorter digit strings are accepted. Say if you would rather keep long EFT references and refuse only numbers that pass the card check digit.
- Sales already stored are not scanned or changed. Notes are not checked.
- **Run:** harness (all checks pass); 3 new front-end tests (143 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** 4 new cases in `PosSaleRulesTest`.
- Next: F1, making shifts that were closed but never posted visible and retryable.

## 0708 — Closed shifts with no posting record now reach the needs-attention list (F1)

- `GET /pos/attention` used to list only shifts whose journal **failed**. It now also lists closed shifts that have **no record of any posting attempt** (for example the app stopped between closing and posting). The banner shows them with "No record that this session was ever posted." and the same **Post again** button, which was already safe to repeat: one journal per shift.
- **Not flooded with history:** only shifts closed since this business's first recorded attempt are included, because older ones predate posting status and nothing is guessed for them. A business with no recorded attempt yet sees none. Shifts closed in the last 10 minutes are left out so one being posted right now is not reported.
- No migration, no setting, no new route or permission; the list is still capped at 50, newest first.
- **Run:** harness for the new rule; 2 new front-end tests (145 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** the new JPQL query (the "first recorded attempt" sub-select is the part most likely to need a fix), 3 new cases in `PosLedgerServiceTest` and 1 in `PosPostingRulesTest`.
- **Known limit:** a legacy shift that was never posted and closed before posting status existed is still not listed here; the Ledger check (0706) shows takings by shift for any date range and the owner can judge those.
- Next: S1, a report of catalogue items with no type that POS treats as stock.

## 0709 — Items with no type: a report for decision S-2 (S1)

- New read-only report `GET /pos/reports/untyped-items?from&to` (**POS_MANAGE**; at most 366 days; South African days). It looks at the catalogue items POS sold in the period (sales only, most sold first, up to 500 distinct items) and lists those whose catalogue entry has **no item type** (POS counts these as stock, per S-2) and those the catalogue **no longer returns**, so they are not assumed checked.
- Screen: **Items with no type** under POS (POS_MANAGE). The summary line always says how many items were checked, so "none" is not read as "everything is fine", and says when only the most sold 500 were checked.
- It changes nothing. The type is corrected in the Catalogue. The explicit `inventory_tracked` property (S2) is not built: it needs a Catalogue change and audit first.
- **Limit:** it covers items POS actually sold, not the whole catalogue, because the Catalogue offers POS no "list all items" call.
- **Fix to my own earlier work:** the 0706 test `PosLedgerReconServiceTest` was missing two imports (`BusinessException`, `LedgerReconResponse`) and would not have compiled. Fixed here.
- **Run:** rules harness (all checks pass); 7 new front-end tests (152 POS and navigation tests pass); `tsc` clean. **Not run (needs your Maven):** the new JPQL query, `PosUntypedItemsServiceTest` (4), `PosUntypedItemsRulesTest` (3), the permission-table row, and the 0706 test I corrected.
- Next: the audits and designs, one at a time, starting with the tax model (OD-02), which belongs in Catalogue and Accounting rather than POS.

## 0710 — Tax model audit and design (OD-02, docs only)

- New `POS_TAX_MODEL_AUDIT.md`: what Catalogue, Invoicing and POS each do about VAT today, eight findings, and six slices (T1 to T6), all off by default.
- **Main finding:** POS ignores the company's VAT setting. Invoicing keeps registered or not, the standard rate and its effective dates, and every other document follows it; POS uses the item's own stored rate or a fixed 15%, and adds VAT on top of the price. A business that is not VAT-registered would still have VAT added at the till. The till also repeats the sums in the browser with a hard-coded 15% label.
- Storage already keeps price and tax apart, so inclusive retail pricing needs a change to how a line is worked out, not a migration of existing rows.
- New questions Q5 to Q7 in the document (non-registered display, item-level effective dates, custom-item classes). Defaults apply if you say nothing.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: the account-sales and tax-invoice audit (OD-10 and OD-13) against CRM and Invoicing.

## 0711 — Account sales and tax invoice audit (OD-10, OD-13, docs only)

- New `POS_ACCOUNT_SALES_AND_TAX_INVOICE_AUDIT.md`: what exists today, nine findings, and slices A0 to A6 and D1, all off by default.
- **Most important finding:** a sale on account produces **no invoice and no ledger entry at all**. Account sales never join a shift, and the shift journal covers only shift sales, so their revenue is in no journal. This is true today for any business using the ACCOUNT method. The Ledger check (0706) counts them under "not in any shift".
- **No home for a credit check:** CRM holds no credit limit or terms; only Fuel's own customer account has them. The decision's "check credit" needs an owner choice (Q8).
- Invoicing can create a **draft** invoice for other modules but it is not safe to repeat (no key) and cannot be issued from outside. Fuel's claim, create, link pattern is the one to copy.
- Questions Q8 to Q11 in the document, with defaults.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: the Supply Chain stock count and R500 variance approval design (OD-07/09).

## 0712 — Stock count and variance approval design (OD-07, OD-09, docs only)

- New `POS_STOCK_COUNT_VARIANCE_DESIGN.md`: a Supply Chain design for stock counts with the R500 per line approval rule, blind counts, reject-for-investigation, and any-value review for theft, fraud, repeated variance and controlled items. Six slices (SC1 to SC6).
- **Findings:** Supply Chain has no stock count at all. Its `inventory/opening` call sets any quantity with no reason and no approval, which would bypass the control, so the design closes it in SC6. The platform's "sole approver" exception would let a one-person business approve its own count, which conflicts with your rule (Q12). A count must add the variance to the current quantity, never set it to the counted figure, or it erases sales made while counting.
- The adjustment changes quantity and stock value in Supply Chain only; Supply Chain posts nothing to Accounting, so any shrinkage entry waits for the cost-of-sales work.
- Questions Q12 to Q14 in the document, with defaults. Q1 and Q3 from earlier still apply.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: the gift card and loyalty design (OD-11).

## 0713 — Gift card, store credit and loyalty design (OD-11, docs only)

- New `POS_GIFT_CARD_LOYALTY_DESIGN.md`: one stored-value engine for gift cards and store credit with an append-only entry ledger, and a loyalty engine (members, points ledger, earn and redeem rules, promotions), plus reports and controls. Slices G0 to G6 and L1 to L6, all off by default.
- **Urgent finding, true today:** the **VOUCHER** tender is not checked against anything. A cashier can ring a sale as VOUCHER while the customer pays cash; expected cash does not change, so the cash-up shows no difference and the takings reach no journal. Slice **G0** is a small stop-gap that refuses VOUCHER unless it comes from an exchange.
- **Store credit has no balance:** a refund given as STORE_CREDIT records no amount owed to the customer.
- Issuing a card must not be booked as revenue; this needs the per-tender shift journal (F2) and the clearing-account codes (Q4) first.
- Questions Q15 to Q20 in the document, with defaults. Q20 asks whether G0 should be built next.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: G0 if you agree, otherwise the offline cash-only update (OD-15).

## 0714 — Setting to refuse the VOUCHER tender (G0, OD-11 stop-gap)

- New setting **Do not accept voucher payments** (`restrictVoucherTender`), **off by default**, in POS settings. When on, a sale paid by VOUCHER, alone or as a split leg, is refused by the server with a plain message and nothing is saved. The voucher leg an exchange builds for itself is never refused. Existing businesses see no change until a manager turns it on.
- Migration V1337 adds `pos_settings.restrict_voucher_tender` (default false; safe to run twice, checked on a scratch database).
- **Correction to 0713:** I wrote that a cashier can ring a sale as VOUCHER. The till screen does not offer VOUCHER; the gap is that the **server** accepts it from any request. The design document is corrected. I also said G0 would show VOUCHER sales as their own line on the Ledger check; that part is **not** built.
- **Run:** check of the rule (all pass); 152 POS and navigation tests pass; `tsc` clean. **Not run (needs your Maven):** 3 new cases in `PosSaleRulesTest`, `PosVoucherServiceTest`, the settings wiring, and the migration on your real database.
- Next: the offline cash-only update (OD-15).

## 0715 — Offline update for decision OD-15 (docs only)

- New `POS_OFFLINE_UPDATE_2026-12-17.md`: cash-only offline selling worked through against the code, with eight slices (O1 to O8). The older `POS_OFFLINE_RESILIENCE_PLAN.md` now points to it.
- **Findings:** the sale has no durable client key (the platform's idempotency filter may not remember a key long enough for a sale uploaded days later), so O1 adds a unique client transaction id and is useful even online; the sale needs both a "sold at" device time and the server's received time; an offline slip cannot get a server `POS-` number, which needs a decision (Q21); a shift cannot be closed from a till that still holds queued sales; the older plan's "encrypted queue" should not be promised because a browser has no safe key store, so the offline cart holds no card or customer data instead.
- **No numbers invented:** the offline allowance and the snapshot age limit have no defaults; offline selling stays off until the owner sets them (Q22, Q24).
- Questions Q21 to Q25 in the document.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: the strengthened financial-integration review (the P-1 qualification), or the first build slice O1, whichever you prefer.

## 0716 — Review of how shifts reach the ledger (P-1 qualification, docs only)

- New `POS_FINANCIAL_POSTING_REVIEW.md`: the four guarantees you asked for (durable delivery, idempotency, retry handling, reconciliation) checked against the code, nine findings, and seven slices (P1 to P7).
- **Holds:** a shift cannot be posted twice (one key, unique index), and a failed post never undoes the close.
- **Gaps found:** a crash between the close and the post leaves no record of intent; Accounting's queue retry does not tell POS, so a shift can show FAILED when the ledger already has it; the amounts posted are not kept, so a later difference is hidden; the journal is dated the day of the post by the server's default clock, not the shift's day in South African time; every tender is debited to the cash account; refunds and voids after close never reach the ledger; there is no automatic retry.
- **Not claimed:** the document does not say the posting is ready for production. It lists P1, P2 and P5 as the first things that close the stale status, the hidden difference and the crash window.
- Questions Q26 to Q28. No numbers are invented for the retry limit.
- Nothing was run; this is read from the code. No code, migration or setting changed.
- Next: P1, P2 and P5 can be built; or the remaining question-driven items.

## 0717 — Ledger check asks Accounting; amounts posted are kept (P1 + P2)

- **P1 — no more stale FAILED.** For a closed shift POS does not have as posted, the Ledger check now asks Accounting (read-only, by the shift's posting key) whether a posted journal exists. If it does, the shift shows as **in the ledger** with Accounting's journal number. The attention banner no longer lists a shift Accounting already holds. A draft journal does not count.
- **P2 — a difference is shown, not hidden.** A shift now keeps the journal id, the total posted and the number of attempts (migration V1338, three new columns on `pos_cash_sessions`; safe to run twice, checked on a scratch database). The Ledger check compares the stored total with what the shift would post now and shows "Journal holds R… the shift would post R… now", with a warning count. Nothing is reposted or edited; a correction is for an accountant. Only the first 200 shifts are compared. Shifts posted before this patch have no stored amount and are never called different.
- New read-only Accounting call `findPostedEntry`. No new setting; nothing changes for the till.
- **Run:** check of the pure rules (all pass); 156 POS and navigation tests pass; `tsc` clean; V1338 twice on a scratch database. **Not run (needs your Maven):** the new cases in `PosLedgerServiceTest`, `PosLedgerReconServiceTest`, `PosLedgerReconRulesTest`, `PosPostingRulesTest`; the Accounting facade call; the Spring wiring.
- Next: P5 (record "pending" in the same transaction as the close, so a crash between close and post leaves a trace).

## 0718 — "Pending" posting status (P5, groundwork)

- A closed shift is now noted as `PENDING` just before its journal is tried, then replaced by the outcome (posted, failed, nothing to post, skipped). A shift still `PENDING` after 10 minutes is listed on the attention banner. Migration V1339 allows the new status (safe to run twice; a wrong status is still refused; checked on a scratch database).
- **What this does not do yet:** the post still runs inside the close, so POS's own `PENDING` is saved together with the outcome and is not visible on its own today. It only shows up once posting is moved out of the close or retried by a sweep (P4). I have corrected the review document to say so rather than claim the crash window is closed.
- The Ledger check shows a stuck `PENDING` shift under "never attempted". No setting; nothing changes at the till.
- **Run:** check of the pure rule (all pass); V1339 twice on a scratch database. Front end unchanged. **Not run (needs your Maven):** the two new cases in `PosLedgerServiceTest`, the new case in `PosPostingRulesTest`, and the new repository query.
- Next: P4 (optional automatic retry, off by default), which is what makes PENDING useful. Retry limit and spacing need your numbers (Q27).

## 0719 — Optional automatic retry of failed ledger posts (P4)

- New setting **Try failed ledger posts again automatically**, **off by default**, with two numbers you choose: the most attempts per shift (the first counts) and the minutes before the next try. **Neither has a default.** With the setting on but either number empty, nothing is retried. The wait before attempt n+1 is the gap times n, so tries thin out; that growth is my choice of shape, not of numbers, and is easy to change.
- A sweep runs every 5 minutes on one node at a time (the platform's lease). For each business that switched it on, it retries shifts that are FAILED, or PENDING for more than 10 minutes, when the gap has passed. A shift that has used all its attempts is left on the attention list for a person. Every retry writes an audit record. Posting is idempotent by key, so a retry can never create a second journal. The sweep never edits a posted journal.
- Migration V1340 adds `auto_retry_posting` (default false), `auto_retry_max_attempts` and `auto_retry_gap_minutes` to `pos_settings`, with a check that the numbers are above zero (safe to run twice; checked on a scratch database).
- Settings API gains `autoRetryPosting`, `autoRetryMaxAttempts`, `autoRetryGapMinutes`. Switch the sweep off for a whole deployment with `pos.posting-retry.enabled=false`.
- **Run:** check of the retry rule (all pass); 158 POS and navigation tests pass; `tsc` clean; V1340 twice on a scratch database, the zero-minute check refused. **Not run (needs your Maven):** `PosRetryRulesTest`, the two new cases in `PosLedgerServiceTest`, the scheduler and its Spring wiring, and the new repository query. A retry against your real Accounting has not been exercised.
- Next: P3 (journal dated on the shift's day, South African time) needs your Q28 answer; otherwise P7 (per-tender totals on the shift).

## 0720 — Takings by payment method for each shift on the Ledger check (P7)

- Each shift on the Ledger check now lists its takings by payment method (sales, refunds, net) as POS recorded them, so an accountant can lay them next to card and bank settlements. The by-method figures add up to the shift's net.
- **What it is not:** POS cannot see settlements and does not pretend to; this is POS's side only. A split sale appears under SPLIT, not broken into its parts, and a refund is listed under the payment method recorded on the refund. Breaking splits into legs needs the payment records and is not built.
- Read-only. No migration, no setting, no new query; the figures come from the grouped rows the check already reads.
- **Run:** check of the grouping and its sum (all pass); 160 POS and navigation tests pass; `tsc` clean. **Not run (needs your Maven):** the new case in `PosLedgerReconRulesTest` and the service mapping.
- Next: P3 (journal on the shift's day, needs your Q28; default off), or the per-tender shift journal F2 (needs Q4).

## 0721 — Optional: date the ledger entry on the shift's day (P3)

- New setting **Date the ledger entry on the day the shift closed**, **off by default**. Off: the entry is dated the day it is posted, exactly as before, so no existing ledger date changes. On: it carries the day the shift closed in South African time, so a repost a week later no longer lands in the later week. It applies only to entries posted after you turn it on; nothing already posted is touched.
- Migration V1341 adds `pos_settings.journal_on_shift_date` (default false; run twice on a scratch database).
- **Caution, written on the setting:** this changes the dates of future entries. Check with your accountant first, especially near a period end. I have not verified whether Accounting refuses entries dated in a closed period; if it does, a repost of an old shift would fail with Accounting's message and show as FAILED.
- **Run:** check of the date rule, including a close at 00:30 South African time (all pass); 160 POS and navigation tests pass; `tsc` clean; V1341 twice. **Not run (needs your Maven):** the new case in `PosLedgerServiceTest`, the new case in `PosPostingRulesTest`, the settings wiring.
- This answers Q28 with its default (off, existing tenants unchanged).
- Next: gift cards and loyalty (G1 onward), tax model T1, or the account-sale slices; F2 still waits for Q4.

## 0722 — Optional: follow the company VAT setting at the till (T1)

- New setting **Follow the company VAT setting at the till**, **off by default**. Off: the VAT rate on each line is the item's own rate (or the platform 15% for a custom item), exactly as before. On: the rate comes from the company's VAT setting in Invoicing on today's date (South African day): a business that is not VAT-registered charges 0% on every line; a registered business charges the company's standard rate on standard items and 0% on zero-rated and exempt items. A custom item counts as standard until the till can choose a class (T4). A sale's stored line keeps the rate it was sold at; refunds still copy the original line.
- POS now depends on Invoicing for this one read-only call (`vatTreatment`), added to POS's allowed module dependencies. I checked the modules Invoicing depends on and none depends on POS, but `ArchitectureVerificationTest` has not been run.
- Migration V1342 adds `pos_settings.use_company_vat` (default false; run twice on a scratch database).
- **Known limit, written on the setting:** the till screen still works out its own preview with a fixed 15%, so with this on the on-screen total can differ from what the server charges. The receipt shows the charged amount. T3 (the server prices the cart and the till shows it) removes that, so turn this on in production only after T3 unless you accept the difference.
- Nothing here is a tax opinion; the tax practitioner approves the treatment first.
- **Run:** check of the rule (all pass); 160 POS and navigation tests pass; `tsc` clean; V1342 twice. **Not run (needs your Maven):** `PosVatRulesTest`, the Spring wiring of the new Invoicing dependency, `ArchitectureVerificationTest`. There is no service-level test of the switch itself; the rule is tested, the call site is not.
- Next: T3 (server prices the cart), then T2 (inclusive prices).

## 0723 — The server prices the cart; the till shows its numbers (T3)

- New read-only `POST /pos/price-cart` (POS_SELL). It prices the lines exactly as a sale would (line discounts, sale discount, VAT per line, the VAT setting from 0722 when on) and saves nothing, checks no stock and moves none.
- The totals arithmetic that sat inside `processSale` is moved, unchanged, into one pure rule that the sale and the price-cart call both use, so they cannot drift apart. Four known cases (plain, line discount, sale discount, mixed rates) give the same numbers as before; I checked the rule against hand-worked figures, **not** against the old code running, which I cannot run here.
- The till now shows the server's subtotal, VAT and total. While the answer is on its way, or if it fails, it falls back to its own sums, never mixing the two. The fixed "VAT (15%)" label is gone: it shows the real rate when every line has the same one, otherwise "VAT". This removes the mismatch noted on the 0722 setting.
- No migration, no setting. Behaviour with the 0722 setting off is unchanged except that the VAT label no longer claims 15% when it is not.
- **Run:** check of the pricing rule and label (all pass, against a stand-in for the line class); 163 POS and navigation tests pass; `tsc` clean. **Not run (needs your Maven):** `PosPricingRulesTest`, the sale tests after the refactor (`PosServiceCharacterisationTest` and the other POS sale tests are the real check that nothing moved), the new route row in `PosControllerPermissionsTest`, and the Spring wiring. **Please run the POS test set before relying on this patch**, because it touches the sale path.
- Next: T2 (VAT-inclusive prices, off by default).

## 0724 — VAT-inclusive price arithmetic (T2 groundwork, nothing wired)

- New pure rule `PosInclusiveRules`: splits a shelf price into net and VAT so the two always add back to the price to the cent; prices a line with its discount taken off the shelf price; shares a sale discount over inclusive lines; and works a refund from the **stored** gross and VAT of the sold line, so returning a whole line returns exactly what was charged.
- **Not wired in, no setting, no migration.** While reading the code to wire it I found that a stored two-decimal unit price cannot be turned back into the shelf price (R10.00 at 15% would come back as R10.01 through the current refund rebuild), and that sale totals, the sale discount, refunds, the exchange quote, receipts, the margin report and the Z-report all assume net prices. A safe wiring has to change them together. The plan, with the order, is written into `POS_TAX_MODEL_AUDIT.md`. I chose not to ship a setting that would give wrong refunds.
- **Run:** check of the rule against hand-worked figures, including 540 amounts that each add back to the gross (all pass); no Java tests run (needs your Maven: `PosInclusiveRulesTest`). Nothing in the sale or refund path changed, so no front-end or Spring check was needed.
- Next: T2b, wiring the sale and price-cart first, then refunds and exchange, then reports, then the setting. Or the account-sale slices, or stock count, if you prefer to leave T2b.

## 0725 — Refunds ready for VAT-inclusive lines (T2b step 1; nothing can create such a line yet)

- A sold line now has a `price_includes_vat` flag (migration V1343, false on every existing line; run twice on a scratch database). No code sets it to true yet and there is no setting, so **every sale and refund behaves exactly as before**.
- The refund path now has a branch for a line with the flag set: it takes back the **stored** gross, VAT and discount of the sold line instead of recomputing from the unit price. A part refund takes its share, and the part that completes the quantity takes exactly what is left, so the parts add up to the charged amount to the cent. I did this first because the refund is where a rounded unit price would have been a cent out (found in 0724).
- **Run:** check of the refund rules against hand-worked figures, including 430 line prices each refunded in seven parts that add back exactly (all pass); V1343 twice. **Not run (needs your Maven):** `PosInclusiveRulesTest`, and the new refund branch (the flag is never true yet, so existing refund tests exercise only the old branch and must still pass; they are the check that I did not disturb it).
- Not yet handled for inclusive lines (later steps): the sale discount shared across refund lines (`linesSum` scaling), the exchange quote, the receipt wording, reports.
- Next: T2b step 2, the sale and price-cart working in inclusive mode behind the not-yet-existing setting, then the setting itself last.

## 0726 — Sale, price-cart and exchange quote can price VAT-inclusive lines (T2b step 2; still switched off)

- One private place now builds a sold line: the old exclusive way, or from a VAT-inclusive shelf price. The sale, the price-cart call and the exchange quote all use it, so they agree. The totals rule handles inclusive lines, including a sale discount (shared over the shelf prices; VAT is the tax part of what is left) and a cart mixing both kinds.
- **There is still no setting.** The switch (`pricesIncludeVat`) always answers false, so **every sale is priced exactly as before**. The exclusive branch calls the same constructor with the same arguments as before.
- **Run:** check of the totals rule for exclusive carts (the earlier cases, unchanged, all pass) and for inclusive and mixed carts against hand-worked figures (all pass), using a stand-in for the line class. **Not run (needs your Maven):** the new cases in `PosPricingRulesTest`, and all POS sale and exchange tests after this change: they are the check that the exclusive path did not move. Please run them.
- Still to do before the setting can exist: the margin report (it would count VAT as margin on an inclusive line), receipt wording, Z-report/reports review, and a decision on how the till and settings screen present it.
- Next: T2b step 3, those reports and the receipt; then the setting.

## 0727 — Receipts and totals read true for VAT-inclusive lines (T2b step 3; still switched off)

- **Checked, no change needed:** the margin report and the sales-by reports. They use each line's total less its VAT (or its total), which is right whether or not the price held the VAT. The margin report would **not** have counted VAT as margin; I was wrong to say so in 0726.
- **Changed, for inclusive lines only:** the sale's stored subtotal is now the shelf total less the tax in the final amount, so "subtotal minus discount plus VAT equals total" still reads true on the receipt, the Z-report and any total made from stored sale figures. A refund of an inclusive line contributes its net to the refund's subtotal the same way. The text receipt adds "Prices include VAT." when any line is inclusive.
- Still switched off: there is no setting, so no inclusive line exists and **every sale, refund and receipt is exactly as before**.
- **Not checked:** the refund "paid versus lines" scaling for a sale discount works on line totals and should hold for inclusive lines, but I have not exercised it; the front-end receipt dialog and printed slip are unchanged and not reviewed for inclusive wording.
- **Run:** check of the identity (subtotal minus discount plus VAT equals total) for inclusive carts with and without a sale discount (all pass; the earlier exclusive cases unchanged and passing). **Not run (needs your Maven):** the new cases in `PosPricingRulesTest` and the POS sale, refund and receipt tests after this change.
- Next: the setting `pricesIncludeVat` itself (off by default, Q2: new tenants only), with a till and settings note. It is the last T2b step.

## 0728 — Setting: prices at the till include VAT (T2b, last step)

- New setting **Prices at the till include VAT**, **off by default for every business**. Off: nothing changes. On, for sales from then on: the price at the till (including a Catalogue item's price) is taken as the full shelf price the customer pays; the VAT is the tax part of it, worked out per line (the 0722 company-VAT setting still decides the rate when it is on). The sold line remembers it was priced this way, so refunds and exchanges take back exactly what was charged to the cent, even if the setting is changed later.
- Migration V1344 adds `pos_settings.prices_include_vat` (default false; run twice on a scratch database).
- **Till:** with the setting on, "Charge" waits until the server has priced the cart, because the browser's own sums are exclusive. The totals and VAT label come from the server (0723).
- **Guidance written on the setting:** turn it on only if your prices really are VAT-inclusive; change it between shifts, because a shift that holds both kinds of sale mixes them in its totals; check with your tax practitioner. Q2 (new tenants only) is a matter of who turns it on: no business has it on unless it switches it on here.
- **Not verified:** a mid-shift change was not exercised; the shift journal posts the shift's stored totals, which are correct for both kinds. Whether Catalogue's own price lists are meant to be inclusive for other modules is outside POS and not changed. I have not reviewed the printed slip or the receipt dialog for inclusive wording beyond the "Prices include VAT." line.
- **Run:** 164 POS and navigation tests pass (new: the setting's flag renders unticked and ticks); `tsc` clean; V1344 twice. **Not run (needs your Maven):** every POS Java test that touches settings, sales, refunds and exchanges, because this reads the setting in the sale path. The whole of T2 (patches 0724 to 0728) is untested against a running system: please run the full POS test set and then try one inclusive sale, a part refund and an exchange in a test business before turning it on anywhere real.
- This completes the tax slices T1 to T3 and T2. Left in that design: T4 (class chooser for custom items), T6 (reporting by tax class), T5 (B2B price lists, waiting on the owner).

## 0729 — Tax class on a custom item (T4, server side only)

- A sale line with no catalogue item may now carry `taxClass`: `STANDARD`, `ZERO_RATED` or `EXEMPT` (case and dashes forgiven). Empty means standard, exactly as before. Zero-rated and exempt charge no VAT on that line; an unknown value is refused in plain words and nothing is saved. Per Q7's default all three are open to any cashier. A catalogue item's own class is never overridden by the request. The sale, the price-cart call and the exchange quote all use it.
- **No till screen change, on purpose:** the till does not sell custom items at all today (a cart line always comes from the catalogue), so there is nothing to put a selector on. The server is ready; a selector belongs with whatever adds custom items to the till.
- The class is **not stored** on the line yet (that comes with T6, reporting by tax class, which needs it for catalogue lines too). The line keeps the rate it was sold at, which is what the receipt, refunds and the ledger use.
- No migration, no setting, no change unless a request sends `taxClass`.
- **Run:** check of the class reading and refusal (all pass). **Not run (needs your Maven):** `PosVatRulesTest` additions, the sale tests (a second constructor on `SaleLineItem` keeps every old five-argument call compiling, but JSON reading of the record with two constructors was not exercised; Jackson 2.18 should pick the full one).
- Next: T6 (store the class on each sold line and report takings by class), or account sales.

## 0730 — Takings by tax class (T6)

- Every sold line now records the tax class it was sold under: a catalogue item's own class (exempt, zero-rated or standard, read the same way the Catalogue reads it), or the class chosen for a custom item (0729). A refund line copies the class of the line it returns. Lines sold before this patch have no class and show as **Not recorded**; nothing is guessed. Migration V1345 adds `pos_transaction_items.tax_class` with a check on the three values (run twice on a scratch database; a wrong value is refused).
- New read-only report **Takings by tax class** (`GET /pos/reports/tax-classes`, POS_MANAGE; new section under Reports): standard-rated, zero-rated, exempt and not-recorded, each with net, VAT and total, sales less refunds, plus a total. It also shows the sales' own VAT and total for the same period and the gap to the lines, because a sale-level discount sits on the sale, not its lines: when there is a gap the screen says so and sends the reader to an accountant.
- **Not a VAT return**, and not tax advice. A business that is not VAT-registered shows its items under their catalogue class with no VAT charged. Takings of the same sale in two classes are split by line, not by sale.
- Nothing changes at the till; no setting.
- **Run:** check of the merge (order, refunds taken off, not-recorded kept apart, empty period; all pass); 170 POS and navigation tests pass (new: the report text rules and screen); `tsc` clean; V1345 twice. **Not run (needs your Maven):** `PosTaxClassRulesTest`, the three new queries (`taxClassSales`, `taxClassRefunds`, and the two transaction-total queries, which I wrote returning a list so a single aggregate row cannot trip Spring Data), the route row in `PosControllerPermissionsTest`, and the POS sale and refund tests (the sale path now looks up the item's class).
- Next: account sales (A0 onward), stock count (SC1 onward), or gift cards and loyalty (G1 onward).

## 0731 — Account sales: own line on the Ledger check, and an optional customer rule (A0, A1)

- **A0, no behaviour change.** On the Ledger check a sale paid on account that sits in no shift is now its own line, **Sold on account, no invoice**, instead of being mixed into "Not in any shift". It still counts as not in the ledger, so the "not in the ledger" total is unchanged. A refund with no shift stays under "Not in any shift". The screen takes its labels from the response, so the front end needed no change.
- **A1, off by default.** New setting **A sale on account needs a customer who is not blocked** (migration V1346, `pos_settings.require_customer_for_account`, default false; run twice on a scratch database). When on, a sale with ACCOUNT as the method, or as a split leg, is refused if no customer was chosen, or if the chosen customer is blocked in CRM. Other methods are never affected. An exchange is never checked, because it keeps the original customer. With the setting off, nothing changes.
- It does **not** raise an invoice and does not check a credit limit (Q8: no credit check yet). The setting text says so.
- **Run:** check of the A1 rule (needs customer, blocked, split leg, other methods, setting off, exchange) and of the A0 grouping (own line, still counted as not in the ledger, refund unchanged; all pass); 171 POS and navigation tests pass (new: the settings box); `tsc` clean; V1346 twice. **Not run (needs your Maven):** `PosSaleRulesTest` and `PosLedgerReconRulesTest` additions, `PosService` (a new settings lookup in the sale path, which returns false when no settings row exists), and the existing sale tests.
- Next: A2 (invoice link columns on the sale), then A3 and A4.

## 0732 — Invoice link on the sale (A2, groundwork)

- Migration V1347 adds three empty columns on `pos_transactions`: `invoice_id`, `invoice_number` and `invoice_state` (NONE, CLAIMED, CREATED, FAILED, NOT_LINKED). Old sales keep NULL, meaning "no link recorded"; nothing is guessed. Two checks: only the five states are accepted, and an invoice id is only allowed with the state CREATED. POS stores the link, never a balance.
- `PosTransaction.linkInvoice` refuses to replace an invoice that is already linked, and `markInvoiceState` refuses to change a sale that has one. `PosInvoiceLinkRules.canMove` states the allowed steps: NONE to CLAIMED to CREATED, FAILED or NOT_LINKED; FAILED may be claimed again; CREATED and NOT_LINKED are final, so an invoice is never made twice and a made-but-unlinked one is never retried blindly.
- **No behaviour change.** Nothing writes or reads these columns yet; A3 will.
- **Run:** check of the allowed steps (all pass); V1347 twice on a scratch database, a wrong state refused, an invoice id with CLAIMED refused, with CREATED accepted. **Not run (needs your Maven):** `PosInvoiceLinkRulesTest`, and any test that builds a `PosTransaction` (new fields only; the constructor is unchanged).
- Next: A3 (raise a draft invoice for an account sale, off by default).

## 0733 — Draft invoice for a sale on account (A3, server only, off by default)

- New setting **Raise a draft invoice for a sale on account** (migration V1348, `pos_settings.invoice_account_sales`, default false). With it off, nothing changes.
- With it on, after a sale paid wholly on account (with a chosen customer) is stored and committed, POS asks Invoicing for a **DRAFT** invoice. Nothing is issued: a person reviews and issues it in Invoicing. The sale is never changed and never undone by a failure; a failure is recorded on the sale and logged.
- The pattern is Fuel's tab invoicing. The steps are not one transaction. One caller wins a guarded claim (a stale claim after 15 minutes may be taken again). A made invoice is linked by a guarded update, and the entity's invoice columns can no longer be written by saving a sale, so a stale copy cannot overwrite them. If an invoice is made but cannot be linked, the sale becomes NOT_LINKED with the invoice id kept, and it is **never invoiced again**; the manager is told not to make another.
- Lines: one invoice line per sale line at its own VAT rate, with the exact net the sale stored (an inclusive line is its total less its VAT). A line whose net does not divide into whole cents per unit goes in as quantity 1. If the lines do not add up to what the customer was charged (typically a sale-wide discount), **no invoice is made**: the sale is marked FAILED with that reason, and the manager raises it in Invoicing. If Invoicing's draft total differs from the sale total, the draft is linked with a note to check it.
- New for managers (POS_MANAGE): `GET /pos/account-invoices` lists sales on account with no finished invoice (newest first, at most 200) with their state and note; `POST /pos/transactions/{id}/invoice` makes or retries one. Rows added to `PosControllerPermissionsTest`. **No screen yet**; the list and retry button come with A4.
- Not covered: a **split** sale with an account leg is not invoiced (only whole ACCOUNT sales); no due date is set (CRM holds no terms); no credit check (Q8); a refund of an invoiced sale is still A6. Sales made before this patch are not invoiced automatically (Q11): the list shows them, and a manager may invoice each one.
- **Run:** check of the line plan (exact quantity and unit, discount, inclusive, whole-cent fallback, sale-wide discount refused, eligibility, total note; all pass); 171 POS and navigation tests pass; `tsc` clean; V1348 twice, and the NOT_LINKED/FAILED id checks. **Not run (needs your Maven):** `PosAccountInvoiceRulesTest`, `PosAccountInvoicingServiceTest`, the new JPQL updates and list query, the controller (a new service dependency), `PosControllerPermissionsTest`, `ArchitectureVerificationTest`, and the POS sale tests.
- Next: A4 (show the invoice on the sale, the list and retry button on screen).

## 0734 — Account sales to invoice: the manager screen (A4, part)

- New section **Account sales to invoice** (Reports group, POS_MANAGE only). It lists sales on account with no finished invoice (the last 200), with the customer, the total and where each one stands in plain words: No invoice made, Being made, Failed (can be retried), Made but not linked. A button makes, or retries, the **draft** invoice. Nothing is issued or sent. The reason a try failed is shown as the server gave it, and stays on screen after the list reloads.
- No retry is offered where an invoice already exists but is not linked (the screen says to find it in Invoicing and not make another), or where the sale has no customer.
- Only front-end code; it uses the two calls added in 0733.
- **Not built (still A4):** the invoice number on the sale's own view, and the invoice's status, paid and credited read from Invoicing. POS stores no balance, and those need a read-on-demand call; they are the next small step.
- **Run:** 177 POS and navigation tests pass (new: the helpers and the screen, including a failed retry keeping its message); `tsc` clean. Nothing on the server changed.
- Next: the rest of A4, or stock count (SC1 onward), or gift cards and loyalty (G1 onward).

## 0735 — Stock count rules (SC1, Supply Chain, nothing wired)

- New `StockCountRules` in Supply Chain: the rules of a count and its variance approval, pure code with no database, no route and no screen. **Nothing calls it yet and no behaviour changes.** It is the base the later slices (SC2 tables, SC3 service) will call.
- Rules, from the owner's decisions of 2026-12-17: a variance whose absolute value at the snapshot cost is **R500 or more** (editable threshold, never below zero) needs a manager; **suspected theft, suspected fraud, a controlled item, or the same item varying in each of the last 3 counts** need one at any value; a variance with **no known cost** goes to a manager rather than through; a zero variance needs nothing. Every reason that applies is kept.
- **The counter cannot approve their own count.** I followed your rule strictly (Q12 default): there is no one-person exception in these rules, so a business with one person cannot approve a count that needs review until a second person holds the permission. A rejection needs a note, and a rejected variance changes nothing.
- **An adjustment adds the variance to what is on hand now.** It is never "set to the counted figure", so a sale made after the snapshot is kept (for example snapshot 10, counted 8, two sold since: 8 on hand becomes 6, not 8). If stock has since fallen below the shortage the adjustment is refused and the item is recounted. Applying twice is refused.
- A **blind** count hides the expected quantity and variance from the counter until it is submitted; a reviewer may see them. The server must do the hiding, not the screen (SC3/SC4).
- Defaults used where you have not answered: Q3 (`SCM_VARIANCE_APPROVE`), Q12 (strict), Q13 (3 counts, this one included), Q14 (editable setting starting at R500). Changing any of them is a small edit here.
- **Run:** check of every rule (threshold edges, absolute value, each flag, reasons kept together, repeated-variance edges, reviewer and rejection rules, delta and negative guard, blind masking, count status after submit and after review; all pass). **Not run (needs your Maven):** `StockCountRulesTest` (the same checks as tests).
- Next: SC2 (migration with the tables, the permissions, the controlled flag and the threshold setting, plus entities and repositories).

## 0736 — Stock count tables, permissions and settings (SC2, nothing uses them yet)

- Migration V1349 (run twice on a scratch database; no change to existing rows): `sc_stock_counts` and `sc_stock_count_lines`; `sc_count_policy` (per business: variance threshold, default R500.00, and how many counts make a variance "repeated", default 3, with checks that the threshold is not below zero and the count is at least 1); and `sc_inventory.controlled`, false for every existing item.
- The line table keeps the snapshot (expected quantity, unit cost, valuation basis AVG_COST) and the decision (variance, amount, reason, status, review reasons, reviewer, note, movement). Database checks enforce the rules even if code is wrong: one line per count and stock record; a rejection must carry its note; an approval or rejection must name a reviewer; **a rejected line can never have a stock movement**; and one movement can back at most one line, so a count is applied once. Tried against the scratch database, each refusal fired and an ordinary line was accepted.
- Two permissions, `SCM_COUNT` (create, fill, submit) and `SCM_VARIANCE_APPROVE` (approve or reject; marked FINANCIAL and "needs a second person"), granted to roles that already hold `SCM_ADMIN`, as V760 did, so nobody loses access.
- The adjustment will be written as an ordinary `ADJUSTMENT_UP` or `ADJUSTMENT_DOWN` movement that points at the count (reference type STOCK_COUNT). Both types already exist and are allowed, so the movement check was not touched and there is no new `COUNT_ADJUSTMENT` type (a small change from the design note).
- Entities `ScStockCount`, `ScStockCountLine`, `ScCountPolicy` and repositories (locked reads for a count and a line, the review and investigation lists, the next number, and the earlier-variance history that feeds the "repeated" rule). The entities refuse illegal steps (submit twice, approve a line not waiting, reject without a note, apply twice, apply a rejected line). **No service, route or screen yet, and no existing behaviour changes.**
- **Run:** migration twice, permission rows and no duplicate grants, and every constraint refusal (see above). **Not run (needs your Maven):** `ScStockCountTest` (entity steps), the new JPQL (the earlier-variance query joins two entities with no declared relation, which Hibernate 6 accepts, but it has not been run), `AuthorityCatalogueCoverageTest` (the two permissions are seeded; nothing yet checks them in a controller) and `ArchitectureVerificationTest`.
- Next: SC3 (the service: create, count, submit, approve, reject, apply, with the audit trail).

## 0737 — Stock count service (SC3, no route or screen yet)

- New `StockCountService` in Supply Chain: create a count, record counted quantities, submit, approve, reject, cancel, read, and the settings. Every decision comes from the pure `StockCountRules` (0735); the service loads, saves, writes the stock movement and the audit trail. **Nothing can reach it until SC4 adds routes, and nothing existing calls it.**
- **Create:** one location; every stock record there, or the items named. Each line keeps a snapshot of the expected quantity and the average cost. The number is `CNT-nnnnnn` from the tenant's sequence.
- **Record and submit:** a variance needs a reason from the list. Submit refuses while any item is uncounted. Lines are decided again with today's settings (so a changed threshold or a newer count counts). A line that needs no manager is **applied at once**; lines that need one wait; the count closes straight away when none waits. If any line cannot be applied because stock has since fallen below the shortage, the **whole submit is refused and nothing changes**, with the message to count that item again.
- **Approve and reject:** the counter cannot review their own line (409 SAME_PERSON); there is no one-person exception (your rule). A rejection needs a note, changes no stock, and the count still closes; the line stays on the **investigation list** until a later count of that item is submitted. Approving applies the variance **to what is on hand now**, under the stock record's lock, once (never "set to counted"), and writes an `ADJUSTMENT_UP` or `ADJUSTMENT_DOWN` movement pointing at the count. A count never changes the average cost.
- **Repeated variance:** the same item varying in each of the last N counts, including this one (N from the setting, 3 by default). A setting of 1 switches the rule off rather than sending every variance to a manager.
- **Blind counts:** for a blind draft read by a non-reviewer, the server leaves out the expected quantity, the variance, the value, the reason codes and the verdict (even the verdict would reveal the difference), not just the screen.
- **Audit trail** (new dependency on the audit module): opened, submitted, adjustment applied (quantity before and after), approved, rejected (expected, counted, variance, amount, reason, why, note), cancelled, and policy changed.
- **Not run (needs your Maven; no Spring, Lombok or JPA is available here, so this code was only read through, not compiled):** `StockCountServiceTest` (12 tests with real entities and mocked repositories: small variance applied and count closed; R500 waits and no stock changes; uncounted refused; counter refused; approval keeps a sale made while waiting; approval refused when stock has moved; rejection; theft, controlled, repeated; blind masking; empty location; negative threshold), `ScStockCountTest`, the JPQL (including the investigation-list query), and `ArchitectureVerificationTest` (Supply Chain now depends on the audit trail). **Treat this as the least-checked patch so far**; a compile error is possible.
- Next: SC4 (routes and permission tests).

## 0738 — Stock count routes (SC4)

- `ScmStockCountController` at `/api/v1/supply-chain/stock-counts`, 12 routes (list a count, open, record, submit, cancel, the manager's review list and investigation list, approve, reject, and the two settings routes). Counting needs `SCM_COUNT`; approving, rejecting, the two manager lists and changing the settings need `SCM_VARIANCE_APPROVE`; `SCM_ADMIN` has both, as on the other Supply Chain controllers; reading also takes `SCM_READ`. The Supply Chain module entitlement is checked first, like the other controllers. The table of routes is in `POS_STOCK_COUNT_VARIANCE_DESIGN.md` section 8.
- The caller counts as a reviewer (and so may see a blind count's expected quantities) only with `SCM_VARIANCE_APPROVE` or `SCM_ADMIN`. A user with only `SCM_COUNT` or `SCM_READ` sees the masked view, which the service builds, not the screen.
- **The routes now make the counting flow reachable.** Existing Supply Chain behaviour is unchanged (`inventory/opening` is still open until SC6). No count exists until someone creates one. No screen yet.
- `ScmStockCountControllerPermissionsTest` pins every route to its exact permissions and fails when a route is added without a row, in the same style as the POS one.
- **Not run (needs your Maven):** that test, `PermissionConsistencyTest` and `AuthorityCatalogueCoverageTest` (the two new permissions are seeded in V1349 and used here), and everything from 0735 to 0737 that the routes now expose. The controller was only read through, not compiled.
- Next: SC5 (screens: count list, count sheet that respects blind, review list, investigation list).

## 0739 — Stock count screens (SC5)

- New section **Stock counts** under Stock in Supply Chain (shown to anyone with `SCM_READ`, `SCM_COUNT`, `SCM_VARIANCE_APPROVE` or `SCM_ADMIN`). Three views: **Counts** (the recent list, **New count** for `SCM_COUNT`), **Waiting for a manager** and **To investigate** (only for `SCM_VARIANCE_APPROVE`).
- **The count sheet:** each item with what the system expects, a box for what was counted, the difference, its value and a reason. A reason list appears only when the typed count differs. **Submit stays disabled until every item has a count**; Save keeps what is typed. A manager sees "Needs a manager" lines with a note box and Approve and Reject buttons (a rejection needs a note, which the server enforces). The server's refusal is shown as it was given, for example "someone else must approve it" or "Count this item again".
- **Blind counts:** when the server hides the expected quantity, the sheet has no Expected, Difference, Value, Reason or Status columns and never asks for a reason. The screen shows what it is sent; the hiding is done on the server (0737).
- **Closed a leak found while building this (server, two small changes):** on a blind count the server used to answer a missing reason with "give a reason", which told the counter which items differed. A missing reason on a blind count is now recorded as **OTHER** ("no specific reason given") instead. Sighted counts are still asked. Review lines now carry their count id so the manager's list can open the count.
- **Run:** 164 Supply Chain and navigation tests pass (new: 8 for the helpers and 6 for the screen, covering the sighted sheet, the blind sheet, submit gating and payloads, the manager's list and approve call, no manager views for a counter, and a refused submit's message); `tsc` clean. **Not run (needs your Maven):** the two server changes (two new service tests: blind reason recorded as OTHER, sighted still asked) and the rest of 0735–0738.
- Not built: a screen for the two settings (threshold, repeated-variance counts; the routes exist), the item names shown on the manager's lists come from the catalogue list and fall back to the id, and no print or export of a count sheet.
- Next: SC6 (close the `inventory/opening` bypass, and link the POS Stock tab to counts when stock lives in Supply Chain). This one changes existing behaviour, so I will ask you about it before building.

## 0740 — Close the opening-stock bypass; link POS Stock to counts (SC6, changes existing behaviour)

- **Changed behaviour, as you chose.** The Supply Chain opening-stock call (`POST /supply-chain/inventory/opening`, `SCM_INVENTORY`) used to set any quantity with no reason or approval. Now it may **set a quantity only on a stock record that has never had a stock movement**. On an item with history, a changed quantity is refused with 409 `USE_STOCK_COUNT` and the message "This item already has stock history, so its quantity cannot be set here. Correct it with a stock count, or add stock with a goods receipt." Nothing is changed when it is refused.
- **Still allowed:** the first opening quantity for a new item; and an opening call that leaves the quantity unchanged, so reorder levels and the bin can still be edited on any item. The rule is `StockCountRules.openingStockProblem`.
- **What to expect:** any item that has already had a movement (including an earlier opening quantity) can no longer have its quantity corrected through this screen's "Set opening stock". Corrections go through a stock count (R500 rule and manager approval apply), a goods receipt or a transfer. If a business relies on re-entering opening stock to fix quantities, that stops working by design. Nothing else calls this method.
- **POS Stock tab:** when a business's stock lives in Supply Chain, the existing note now also links to **Stock counts**, shown only to someone who can see counts (`SCM_READ`, `SCM_COUNT`, `SCM_VARIANCE_APPROVE` or `SCM_ADMIN`). POS holds no count logic.
- **Run:** check of the opening-stock rule (no history sets a quantity; history refuses an increase or a decrease; an unchanged quantity or a missing one is allowed; all pass) and the earlier SC1 harness again (still passes); 178 POS and navigation tests pass (the note's test now covers the link and the permission); `tsc` clean. **Not run (needs your Maven):** `StockCountRulesTest` additions, `ScmService.openingStock` with the new check (an existing-row path), the new repository method `existsByInventoryId`, and any existing Supply Chain test that calls `openingStock` with a mocked movement repository (a mock answers false, so those should be unaffected).
- **Supply Chain stock counts are now complete (SC1 to SC6).** Open for you to answer: Q3, Q12, Q13, Q14 are still on their defaults (see `POS_OPEN_DECISIONS.md`).
- Next: gift cards and loyalty (G1 onward), or offline (O1 onward), or the rest of A4.

## 0741 — Gift card and store credit rules, pure (G1)

- **New, not wired to anything:** `PosCardRules` (no Spring, no database, no table, route or screen). It is the rule book the later slices (G2 to G6) will call. Nothing in the app changes.
- **Balance and retries:** a card's balance is the sum of its entries; entries are only ever added. Each step carries a key (type, sale or refund, card), so a retry is recognised and not added twice.
- **Spending:** only an ACTIVE card that has not reached its expiry may be spent, even before an expiry entry has been written. Partial use is allowed; more than the balance is refused; the balance cannot go negative (checked over a run of 20 redemptions).
- **Refund to card:** only what the sale took from this card, less what already went back, may return. A cancelled or expired card takes nothing back (store credit instead).
- **Cancel and expire:** cancel needs a reason and writes an entry for exactly the remaining balance, so it is reported as cancelled, not dropped. Nothing expires without an expiry date; an expiry entry is written only when the rule is run.
- **Adjust:** needs a reason, a second person to approve (no one-person exception), and cannot take the balance below zero.
- **Issue:** a positive value with at most two decimals; store credit needs a customer; the single-card and daily limits are the owner's values and there are none by default.
- **The code (a bearer secret):** `GC-XXXX-XXXX-XXXX`, 12 characters from a 32-letter alphabet without I, L, O or U (60 bits, from `SecureRandom`). Typing style does not matter (case, spaces, dashes, O read as 0). Only a keyed hash (HMAC-SHA256 with a secret the platform will supply) and the last four are kept; screens and slips show the masked form. The format never contains a 13 to 19 digit run, so the card-number guard from 0707 cannot mistake a code for a card number (checked on 5,000 generated codes).
- **Wrong codes:** a count of misses and a lock for a period. The limit and the period are the owner's numbers; the rule has no default.
- **Run:** a javac check of all of the above passed (including 5,000 generated codes). **Not run (needs your Maven):** `PosCardRulesTest` (written, JUnit/AssertJ, not compiled here).
- **Open for you, defaults apply:** Q15 (no expiry unless set), Q16 (unused balances left to the accountant), Q19 (system-generated codes), the new permission names, and the lock limit and period.
- Next: G2 (migration, entities, repositories, permissions). Cards stay out of the ledger until F2 and Q4.

## 0742 — Gift card tables, entities, repositories and permissions (G2)

- **New, unused until G3:** migration **V1350** (re-runnable), `PosCard`, `PosCardEntry`, `PosCardRepository`, `PosCardEntryRepository`. No route, screen or sale uses them, so nothing in the app changes.
- **`pos_cards`:** kind (gift card or store credit), the code's keyed hash (unique per business) and last four, status, face value, a cached balance, customer, source sale or refund, expiry, who issued, activation, cancellation (who, when, why), and the failed-lookup count and lock time. The code itself is never stored.
- **`pos_card_entries`:** append-only ledger with a unique idempotency key per business. **A database trigger refuses any update or delete**, so history cannot be rewritten even by a bug or a direct query.
- **Checks the database enforces:** face value above zero; balance never below zero; store credit needs a customer; an active card has an activation time; a cancelled card has a time and a reason; a cancelled or expired card holds nothing; each entry type has the right sign (issue and return positive, redeem negative, activate zero, expire and cancel zero or negative); a manual adjustment needs a reason and an approver who is not the person who made it.
- **Entity design (as with Fuel and 0733):** the status, balance, activation, cancellation and lookup columns are not writable from the entity. They change only through guarded updates on the repository (`moveBalance` only if the balance is still what the caller read, `activate`, `cancel`, `expire`, `setLookupState`), called with the card row locked (`lockOne`), together with the entry that explains the change.
- **Repository checks for later:** `cardsOutOfBalance` lists any card whose cached balance differs from its entries (should be empty), `outstandingBalance` is the liability total on active cards, `issuedSince` is for the daily limit, `findDueToExpire` is for the expiry run, `redeemedBySale` is for the refund-to-card limit.
- **Permissions seeded:** `POS_CARD_ISSUE`, `POS_CARD_ADJUST` (needs a second person), `POS_LOYALTY_ADMIN`. **Granted to no role**, because issuing and adjusting stored value is a new power; an administrator grants them. Names are still yours to confirm.
- **Run:** V1350 ran twice on a scratch Postgres with no errors and no duplicate permission rows; every refusal above fired (duplicate hash, store credit with no customer, zero face value, active with no activation, cancel with no reason, cancelled with a balance, negative balance, duplicate key, wrong signs, adjustment with no approver or a self-approver, update and delete of an entry), and valid cards, issue, adjustment and redemption entries were accepted. **Not run (needs your Maven):** the new JPQL, the entities mapping, `PosCardTest`, `AuthorityCatalogueCoverageTest` and `PermissionConsistencyTest` for the three new permissions.
- Next: G3 (issue a card as a sale line, excluded from revenue; activation; lookup with attempt limits). That changes how a sale is totalled, so I will check the existing sale path first.

## 0743 — Gift card service, routes and settings (G3a, off by default)

- **Off until you turn it on.** New table `pos_card_settings` (V1351; no row means off). **Turning cards on needs the lock numbers** (how many wrong codes, and for how many minutes) because you have given no default, **and** a server secret: set the property `handyflow.pos.card-code-secret` (any long random value; keep it in your secrets store, not in the repository). Without the secret nothing works and the settings route refuses to turn cards on. Optional settings: most one card may hold, daily issue limit, expiry months (none unless set).
- **Routes** (`/api/v1/pos/cards`): `GET`/`PUT /settings` (read: POS_READ or POS_ADMIN; change: POS_ADMIN), `POST /lookup` (POS_SELL), `GET /{id}` (POS_CARD_ISSUE, POS_CARD_ADJUST, POS_MANAGE or POS_ADMIN), `POST /{id}/activate` and `POST /{id}/cancel` (POS_CARD_ISSUE). **There is no route that issues a card on its own**, so there is no way to create value without a sale or refund behind it; issuing is a service method for G3b (sale line) and G5 (refund).
- **Issue** makes a PENDING card (cannot be spent), writes the ISSUE entry, applies your single-card and daily limits and the expiry period, and returns the full code **once**. **Activate** is allowed once, on a pending card. **Cancel** needs a reason and takes off exactly what remains.
- **Lookup:** the code is normalised (case, spaces, dashes) and hashed. Every kind of miss (badly formed, unknown, locked) gets the same plain message, so a caller learns nothing. Misses count against the **person asking**, not a card (a wrong code matches no card, so there is no card to lock). After your number of misses that person's lookups are refused for your period; a hit clears the count; other people are unaffected. **This count is held in memory on one server and resets on a restart.** The per-card columns for this stay unused.
- **Never logged:** the code, its hash and the secret never appear in an audit row, an error or a response (a test checks the audit row). Audit actions: `POS_CARD_SETTINGS`, `POS_CARD_ISSUED`, `POS_CARD_ACTIVATED`, `POS_CARD_CANCELLED`.
- **Not built (G3b):** selling a card at the till. Until then nothing can create a card, and nothing can spend one (G4), and no ledger entry is made. Unchanged: sales, revenue, VAT, shifts and the journal.
- **Run:** V1351 ran twice on a scratch Postgres with no errors; its checks refused turning on without lock numbers, a zero lock count, a zero expiry and a zero limit, and accepted a valid row. A javac check of the new settings rule and the earlier card rules passed. **Not run (needs your Maven):** `PosCardServiceTest` (10 tests), `PosCardControllerPermissionsTest`, the new `PosCardRulesTest` case, and compiling the service, controller and entity (**the service, controller and settings entity have never been compiled**; a compile error is possible).
- Open for you: the secret value, the lock numbers, and Q15 (expiry) before turning cards on in a real business.
- Next: G3b (sell a card as a sale line, excluded from revenue and VAT), after I read how a sale is totalled and posted.

## 0744 — Sell a gift card (G3b), a separate route that leaves sales alone

- **Design choice (yours to overrule):** the design doc said a card would be a sale line. I built it as its own route, `POST /api/v1/pos/cards/sell`, so `processSale`, sale totals, VAT, revenue lines, reports, shifts and the journal are **not touched**. A card therefore cannot be counted as revenue or VAT by accident, and nothing existing can change. The cost: a card sale is not on the same slip as goods, and has no sale number yet.
- **Who:** `POS_CARD_ISSUE` (the till header `X-Pos-Till` is honoured as for sales). Nobody gets it automatically; grant it to those who may sell cards.
- **Pay by:** cash, card or EFT only. Account, voucher and split cannot buy a card. Cash must cover the value (change is returned). Card and EFT need the approval or reference from the machine or bank, and it is refused if it looks like a card number.
- **Cash:** goes into the open drawer as a **paid-in** with the reason "Gift card sale", so the till's expected cash includes it and the cash-up balances. It needs an open session (and the right person on a till), otherwise nothing is made. It does **not** need the "cash drops and paid-outs" setting. It is not revenue and not VAT.
- **The card:** made, activated and returned with its code **once**, all in one transaction with the cash entry: if a step fails none is kept. A retry with the same `clientKey` finds the first card (no code this time, `repeat: true`) and takes no more cash.
- **Audit:** `POS_CARD_SOLD` with method, amount, last four, session and (for card/EFT) the reference; never the code.
- **Not done, recorded:** (1) no numbered till slip for a card sale (OD-13) and the code is not printed by any screen yet; (2) the cash taken is in the drawer but **posts nothing to the ledger**: the shift journal books cash from sales, so a day with card sales will show the drawer holding more cash than the journal explains, until F2 and Q4 add the liability line; (3) card and EFT payments are not stored as payment rows, only in the audit; (4) the **Ledger check does not yet show card sales**. Do not turn gift cards on in a real business until you have accepted (2).
- **Run:** a javac check of the new payment rule passed. **Not run (needs your Maven):** `PosCardSaleServiceTest` (5 tests), the new `PosCardRulesTest` cases, the updated permissions test, and compiling `PosCardSaleService`, the new `PosService.recordCardSaleCash` and the controller change. **Never compiled so far:** `PosCardService`, `PosCardController`, `PosCardSettings`, and these.
- Next: G4 (spend a card as a tender on a sale, including part payment and refund back to the card). That one does touch `processSale`, so I will read the tender and refund paths first. Or tell me to do the ledger check line and slip first.

## 0745 — Pay a sale with a gift card (G4a). Refunds and voids of such sales are refused for now

- **How it works:** the till sends `GIFT_CARD` as the payment method (the card pays the whole total) or as a leg of a `SPLIT` sale with the code in the reference and the amount in the leg. Before anything is stored, the code is looked up (with the 0743 lock on wrong codes), the card is checked (active, not expired, enough balance for a stated leg), and the request is rewritten so the stored sale, split record, payment rows and audit only ever hold **the masked card** (`GC-••••-••••-4T8B`), never the code. After the sale and its total exist, the money is taken off the card **in the same transaction**: if a card cannot cover it (it was spent by another till a moment ago), the whole sale, stock included, is undone. A card named twice is one redemption for the sum. A retry of the same sale takes nothing twice.
- **No change to the database's allowed payment methods:** the sale is stored as a VOUCHER payment. So the existing "refuse VOUCHER" setting (G0) still refuses a typed VOUCHER and does **not** stop a real, checked gift card. Everything that treated VOUCHER before treats a card payment the same way (a single card sale joins no cash session; a split sale joins the session).
- **A sale with no gift card is untouched:** the new code runs only when a card is named, and is skipped altogether when gift cards are off.
- **Refused for now (G4b not built):** a refund, a void or an exchange of a sale a gift card paid for, with the message "This sale was paid by gift card. Refunds and voids of a sale paid by gift card are not available yet; ask a manager." A card cannot be used inside an exchange either. This is deliberate: refunding such a sale in cash, or voiding it without putting the money back on the card, would lose value. **Check this before relying on it: a customer who returns goods bought with a gift card cannot be refunded in POS until G4b.**
- **Ledger, same caution as 0744:** the shift journal debits cash for every sale in a session, including the card-paid part of a split sale, and a single card sale reaches no journal. Nothing relieves a card liability yet (F2, Q4). Do not turn gift cards on in a real business until you have accepted this.
- **Run:** a javac check of the tender rewriting (plain sale unchanged; single and split rewritten with only the mask; bad tenders caught) passed. **Not run (needs your Maven):** `PosCardTenderTest`, `PosCardRedeemerTest`, the new `PosCardServiceTest` cases, and — important — **the existing POS sale, refund, void and exchange tests, because `processSale`'s first lines, three guards in refund, void and exchange, and a new optional field changed.** None of the new classes (`PosCardRedeemer`, `PosCardTender`, `PosCardService`) has been compiled.
- Next: G4b (refund back to the card, and voids), then G5 (store credit from refunds, and the exchange on it).

## 0746 — Refund and void of a sale paid by gift card (G4b, with one limit)

- **Void:** voiding a sale a gift card paid for puts back on each card everything the sale took from it that has not already come back, in the same transaction. If a card is cancelled, expired or past its expiry date, the **void is refused** (nothing changes); there is no store credit yet (G5).
- **Refund:** a refund of such a sale goes back **onto the card(s) that paid**, in the order they were used, never more than each paid less what has already gone back. The refund is stored with method VOUCHER and **cannot be paid another way** (a different method is refused with a message). Each card entry refers to the original sale, so a card's history reads sale, refund, refund.
- **The limit (read this):** if the refund is **bigger than what the card(s) paid**, it is refused whole, with "up to R…" in the message, and nothing is changed. Example: a sale paid R60 cash and R40 gift card can be refunded up to R40; refunding the whole R100 cannot be done in POS yet. Splitting the refund across card and cash needs the refund transaction to carry two methods, which would change the cash-up, so I did not do it blind. It is the next item (G4c), and until then a manager must handle that case outside POS.
- **Still refused:** an exchange of a card-paid sale, and a gift card inside an exchange.
- **Safety:** every return is once-only (a repeat does nothing), under the card's row lock, audited as `POS_CARD_RETURNED`, and checked against what the sale took (a card can never receive more than it paid). The refund's checks all run before anything is written, so a refusal leaves no half-made refund.
- **Ledger:** the same caution as 0744 and 0745. A VOUCHER refund is treated like any other refund in the shift journal; nothing relieves or restores a card liability until F2 and Q4.
- **Run:** a javac check of the return allocation (in order, capped per card, leftover reported, nothing for a cancelled, expired or lapsed card) passed. **Not run (needs your Maven):** the new `PosCardRulesTest`, `PosCardRedeemerTest` and `PosCardServiceTest` cases, and **the existing POS refund and void tests** (`processRefund` and `voidTransaction` changed; a sale with no gift card follows the old path). `PosCardRedeemer` and `PosCardService` have still never been compiled.
- Next: G4c (refund split across card and cash) or G5 (store credit from refunds, and the exchange on it). Your call.

## 0747 — Store credit for a STORE_CREDIT refund (G5a), a separate step

- **The gap this closes:** a refund given as STORE_CREDIT used to be only a stored promise: no balance, nothing the customer could spend. Now a manager (with `POS_CARD_ISSUE`) can turn it into a real card: `POST /api/v1/pos/cards/store-credit/{refundId}`.
- **Why a separate step:** the refund path is unchanged (still no change to sales, refunds, exchanges or the journal). The refund is made as before; this then issues store credit for **exactly the refund's total**, for **the sale's customer**, activated, once. The database now enforces one card per refund (`uq_pos_cards_source_refund`, migration V1352) and one card per card sale.
- **Refused:** a sale (not a refund), a refund not completed, a refund not given as STORE_CREDIT, a sale with no customer, and a zero amount.
- **The code is shown once.** Asking again for the same refund returns the card without the code (`repeat: true`) and makes nothing new. If the code is lost, the card has to be cancelled by a manager; there is no way to show it again, by design. (A "cancel and reissue" step is not built.)
- **Caution:** the single-card and daily issue limits you set for gift cards also apply to store credit, because it is issued by the same code. If you set a low limit, a large refund as store credit can be refused.
- **Not built (G5b):** the exchange's voucher leg is still an unchecked voucher, not a real card redemption; and a void or refund of a card-paid sale whose card is cancelled or expired is still refused instead of becoming store credit.
- **Run:** V1352 ran twice on a scratch Postgres with no errors, and a second card for the same refund was refused by the database; a javac check of the store credit rule passed. **Not run (needs your Maven):** `PosStoreCreditServiceTest`, the new `PosCardRulesTest` case, the updated permissions test, and compiling `PosStoreCreditService`. No existing POS code changed in this patch except `PosCardController`.
- Next: G6 (expiry run, a cancel-and-reissue, and the liability report), then loyalty L1 onward. F2 and Q4 still stand between cards and the ledger.

## 0748 — Gift card expiry run, replacing a lost card, and the liability report (G6)

- **Expiry run:** `POST /api/v1/pos/cards/expire-due` (`POS_CARD_ISSUE`). For every active card that has reached its expiry date it writes an EXPIRE entry for whatever balance remained, marks the card expired, and audits it (`POS_CARD_EXPIRED`). **It runs only when someone asks.** There is no scheduler, on purpose: what to do with unused balances in the books is the accountant's decision (Q16), and the run creates the evidence of what lapsed. A card spent or cancelled in the meantime is skipped; running it twice does nothing the second time. Until it is run, an expired card is already unspendable (the rules check the date), and the liability report shows its balance as "due to expire".
- **Replace a lost card:** `POST /api/v1/pos/cards/{id}/reissue` (`POS_CARD_ADJUST`, reason required). The old card is cancelled (its balance taken off) and a new one is made for the same balance, same kind and customer, and **the same expiry** (a replacement does not extend the value's life). No new money is created: the liability moves between cards. Only an active, in-date card with a balance can be replaced. The new code is shown once. Audited as `POS_CARD_REISSUED`; the old card's cancel reason reads "Replaced: …".
- **Liability report:** `GET /api/v1/pos/cards/liability` (`POS_CARD_ISSUE`, `POS_CARD_ADJUST`, `POS_MANAGE` or `POS_ADMIN`). Shows cards and balance by kind and status; the outstanding total; what was issued, redeemed, returned, adjusted, expired and cancelled; the balance expiring in 30 days and the balance already past expiry awaiting the run; and **a proof**: the entries less the balances, which **must be zero**, plus the count of cards whose stored balance differs from their own entries (**must be zero**). Either being non-zero means something wrote a balance without an entry and should be looked into before anything is posted to the ledger.
- **Still not built:** a manual balance adjustment (the rule is in `PosCardRules` and the table enforces a reason and a second person; the sign-off flow is not built), a screen for any of this (all of cards is API-only so far), and the ledger side (F2, Q4).
- **Change inside `PosCardService.issue`:** its card-making steps were moved into a private `mint` so replacing a card shares them. Behaviour is the same, but it is new, uncompiled code.
- **Run:** a javac check of the replace rule and the liability proof passed; on a scratch Postgres a scenario (issued, redeemed, expired, cancelled-to-zero) gave entries 60.00 = balances 60.00 with zero drift, and tampering with one balance by a cent was caught as drift. **Not run (needs your Maven):** the four new `PosCardServiceTest` cases, the new `PosCardRulesTest` cases, the updated permissions test, the new JPQL (`balanceByKindStatus`, `expiringBalance`, `dueBalance`, `sumByType`), and compiling the changed `PosCardService`.
- Next: loyalty L1 (members and recorded consent) onward, or the card screens. Tell me which; otherwise L1.

## 0749 — Loyalty members and recorded consent (L1). No points yet

- **Off until you turn it on** (`pos_loyalty_settings`, V1353; no row means off): `GET`/`PUT /api/v1/pos/loyalty/settings` (change needs `POS_LOYALTY_ADMIN`, which nobody has by default).
- **Enrolment needs recorded consent (Q18, default applied):** `POST /api/v1/pos/loyalty/members` (`POS_SELL`, so a cashier can enrol at the till). The customer must exist, not be blocked, and have an **active CRM consent record that lists the purpose `LOYALTY`**. The consent's id is kept on the member as the evidence. Without it the answer is "This customer has not agreed to the loyalty programme. Record their consent in CRM first (purpose LOYALTY)." To give consent, use the existing CRM consent screen or route with purposes including `LOYALTY` (the purpose list in CRM is free text, so the word must match; case is ignored). If you would rather accept `MARKETING` or another purpose, that is one constant (`PosLoyaltyRules.CONSENT_PURPOSE`).
- **New small CRM method:** `CrmFacade.activeConsentFor(tenant, customer, purpose)` returns the consent id only when it is not withdrawn, not past its retention date, and lists the purpose. Its default answer is "no consent", so a stand-in that does not override it can never let anything through. This is the only change outside POS.
- **Withdraw:** `POST …/members/{customerId}/withdraw` (`POS_LOYALTY_ADMIN`, reason required). The row and history are kept; a withdrawn member can come back later, on a fresh consent. Enrolling a current member again changes nothing. Members are listed (`GET …/members`, latest 200) and viewed (`GET …/members/{customerId}`, `POS_READ`).
- **Not done, recorded:** (1) if a customer **withdraws their consent in CRM**, their loyalty membership is not withdrawn automatically; L2 will check the consent is still live before earning points, and the member list will show it; (2) there are no points, no earning, no redeeming and no screen; (3) nothing in a sale mentions loyalty.
- **Run:** V1353 ran twice on a scratch Postgres; its checks refused a second membership for a customer, a withdrawn member with no reason, a negative points balance and an unknown status. A javac check of the enrolment and withdraw rules passed. **Not run (needs your Maven):** `PosLoyaltyRulesTest`, `PosLoyaltyServiceTest`, `PosLoyaltyControllerPermissionsTest`, the new `CrmFacadeImplConsentTest`, the existing CRM facade tests (the facade gained a method), and compiling the loyalty entities, repositories, service and controller (none has been compiled). `AuthorityCatalogueCoverageTest` already covers `POS_LOYALTY_ADMIN` from 0742.
- Next: L2 (the points ledger and earning on a completed sale, once per sale, no cash value). That touches `processSale`, so I will read it again first.

## 0750 — Loyalty points ledger and earning on a sale (L2)

- **Earning is off until you set a rate.** `PUT /api/v1/pos/loyalty/settings` now takes `earnRate` (points per rand of the sale total; **no default**; empty means no earning; at most 1000). Loyalty must also be on. New table `pos_loyalty_entries` (V1354) is the points ledger, append-only (a database trigger refuses edits and deletes) with signs enforced (earn and bonus positive; redeem, reversal and expiry negative; an adjustment needs a reason). A member's balance is a cache of their entries, moved only together with an entry, under the member's row lock, and only if it is still what was read.
- **How a sale earns:** right after a sale commits, `PosController` asks the loyalty service to earn for it. It earns **once per sale** (the key is the sale), whole points, **rounded down**, on the sale's **total** (VAT included, any payment method), if the sale has a customer who is an **active member** whose **LOYALTY consent is still on record in CRM**. Points have **no cash value** (Q17); nothing here says what one is worth.
- **It can never fail or undo a sale.** The call is made after the sale has committed and anything it throws is caught and logged. A sale it missed (for example because the member's points were being changed at that instant) can be caught up by a manager: `POST /api/v1/pos/loyalty/earn/{saleId}` (`POS_LOYALTY_ADMIN`), which is once-only and **says why** when it gives nothing (not on, no rate, a refund, not completed, no customer, not a member, consent gone, too small, already earned).
- **Also:** `GET /api/v1/pos/loyalty/members/{customerId}/points` (`POS_READ`) lists a member's latest 100 entries. `entries.membersOutOfBalance` is the drift check, to be used by the L6 report.
- **Choices I made that you can overrule:** the spend is the sale total (not net of VAT, and gift-card-paid parts count as spend); account sales earn; nothing is excluded by category yet; a sale that was later fully refunded can still be caught up (refund reversal is L4, built in 0751).
- **Not built:** redeeming points (L3), reversing points on a refund (L4), promotions (L5), the loyalty report (L6), point expiry, and any screen.
- **Run:** V1354 ran twice on a scratch Postgres; its checks refused a duplicate key, a wrong-signed entry, an adjustment with no reason, any edit or delete of an entry, and a rate of 0 or 1001. A javac check of the points rule (including 115.50 × 1.5 = 173 and the order of "why not" reasons) passed. **Not run (needs your Maven):** the new `PosLoyaltyRulesTest` and `PosLoyaltyServiceTest` cases, the updated permissions test, **the existing POS controller and sale tests (`PosController` gained a constructor dependency and a call after the sale)**, and compiling `PosLoyaltyService`, `PosLoyaltyEntry`, the repositories and the controller change (never compiled).
- Next: L3 (redeem points on a sale), which needs your decisions on what a point is worth; I will ask rather than guess. Or L4 first (reverse points on a refund), which needs none.

## 0751 — Points follow the money: reversal on refund and void (L4)

- **No migration.** Uses the 0750 ledger: a new entry type REVERSE (negative points, referencing the sale) written with a once-only key per refund (`REVERSE:<refundId>`) or per void (`REVERSE:VOID:<saleId>`).
- **How much:** the share of the sale refunded so far, **rounded down**, minus what was already taken back; **a sale refunded in full, or voided, gives back every point it earned** (so four 25% refunds add up to exactly what was earned). Never more than what the sale earned, and **never more than the member's balance**: the balance cannot go below zero, so if the member has already lost points another way, the gap is returned as a `shortfall` and written to the audit, not hidden.
- **When:** after the refund, exchange refund or void has committed, `PosController` asks the loyalty service. It never fails or undoes the refund or void; a failure is logged. It needs no consent and does not care whether the programme is now off or the member withdrew, because it only takes points away.
- **Catch-up** (`POS_LOYALTY_ADMIN`, once-only, says why when it does nothing): `POST /api/v1/pos/loyalty/reverse/refund/{refundId}` and `POST /api/v1/pos/loyalty/reverse/void/{saleId}`.
- **Choices you can overrule:** a refund of one item takes back points in proportion to money, not per item; a sale that earned nothing takes nothing back; points taken back are not given back if a refund is later undone (refunds cannot be undone today).
- **Not built:** redeeming points (L3), promotions (L5), the loyalty report (L6), point expiry, any screen.
- **Run:** a javac check of the reversal rule passed, including a loop over many earn sizes proving four 25% refunds always total exactly the points earned and never more. **Not run (needs your Maven):** the new rule and service test cases, the updated permissions test, **and the existing POS controller refund, void and exchange tests** (those endpoints now call the loyalty service after they commit). `reverse` and the new repository query (`sumForSale`) have never been compiled.
- Next: L3 needs your decision on what a point is worth (Q17). L5/L6 do not. Say which.

## 0752 — Loyalty report (L6)

- **No migration, read-only.** `GET /api/v1/pos/loyalty/report?days=30` (`POS_LOYALTY_ADMIN`, `POS_MANAGE` or `POS_ADMIN`; days 1 to 366, default 30) returns, in **points only, never a cash value** (Q17): active and withdrawn members; points outstanding (held by active members; a withdrawn member's points are not counted); points earned (sales plus bonus), taken back (and that as a whole percent of earned, rounded down), redeemed, expired and adjusted in the period.
- **Drift check:** `outOfBalance` counts members whose cached balance differs from the sum of their entries, with up to 50 ids. **It should always be 0.** Anything else means the ledger and a balance disagree and needs looking at before you trust the numbers.
- Redeemed and expired show 0 until L3 and point expiry exist.
- **Not built:** a report screen, export, per-member or per-day breakdown, promotions (L5), redeeming (L3).
- **Run:** a javac check of the period and percent rules passed. **Not run (needs your Maven):** the new rule and service test cases, the updated permissions test. The report service method and its three new repository queries have never been compiled.
- Next: L5 (promotions) needs a rule from you on what a promotion is (for example bonus points on a date range or a category); L3 needs Q17. I will ask before either. Everything else listed in the design doc as "not built" for gift cards (G4c, G5b, manual adjust, till slip, screens) needs no decision.

## 0753 — Gift card balance adjustment by two people (G7)

- **Migration V1355** `pos_card_adjustments`. A request is a row; **nothing moves until a different person approves it**. The database refuses: a zero change, a blank reason, a decided request with no decider or a decider who is the requester, a refusal with no note, and an unknown status.
- **Routes** (all `POS_CARD_ADJUST`, which is granted to no role until you grant it): `POST /api/v1/pos/cards/{id}/adjustments` (ask: `change` and `reason`), `GET /api/v1/pos/cards/adjustments?status=PENDING` (default PENDING; also APPROVED, REJECTED), `POST /api/v1/pos/cards/adjustments/{id}/approve`, `POST /api/v1/pos/cards/adjustments/{id}/reject` (a note is required).
- **Rules:** only an ACTIVE card; change is not zero and has at most two decimals; a reason of at most 200 characters; an **increase cannot be more than the single-issue limit** when you set one; the balance can never end below zero. Everything is **checked again at approval** (the balance or the card may have changed since): a reduction that no longer fits, or a card no longer active, is refused and the request stays pending for the approver to reject.
- **On approval:** one append-only `ADJUST` card entry (created by the asker, approved by the approver, key `ADJUST:<request>`) and the balance move together, in one transaction, under the card's row lock; the request is locked too, so two people cannot decide it at once. Audited: requested, adjusted (before and after balance, both people), refused.
- **Ledger:** like the rest of gift cards, **an adjustment posts nothing to the accounts** (F2/Q4). It changes what the card owes the customer, so the accountant must be told about each approved adjustment until F2 exists; the liability report (0748) will show it in its "adjusted" movement and its proof still agrees.
- **Not built:** a screen; a limit on how much one person may approve in a day; notifying the approver.
- **Run:** V1355 ran twice on a scratch Postgres and its checks refused each bad row above and accepted a valid pending, approved and refused row. A javac check of the two new rules passed. **Not run (needs your Maven):** the new rule and service tests (`PosCardAdjustmentServiceTest`) and the updated permissions test. `PosCardAdjustmentService`, the new entity and repository, the controller change, and the two methods in `PosCardService` made package-private (`requireOn`, `lock`) have never been compiled.

### G4c (mixed card-and-cash refund) is not built, and needs a decision from you

Today a refund of a sale paid partly by gift card goes only back to the card, up to what the card paid, and a bigger refund is refused whole. To let the rest go back by cash, card or EFT, the refund would be one transaction with two ways of paying. **The cash-up reads a refund's single method and its full total** (`sumCashRefundsBySession`), so a cash-tagged mixed refund would take the card part out of the drawer too, and the end-of-shift expected cash would be wrong. I did not change the cash-up blind. Options: (a) split such a refund into two linked refund records, one back to the card and one by the chosen method (safest for the drawer; changes how refunds are listed); (b) give the cash-up the cash part only; (c) keep refusing, and issue the difference as store credit instead (G5b, no drawer effect). Tell me which and I will build it.

## 0754 — Refund a gift-card sale as store credit (G5b, option c for G4c)

- **No migration, no new route.** When a sale a gift card paid for is refunded and the request names `refundMethod: "STORE_CREDIT"`, the refund is recorded as STORE_CREDIT and **the original card is not touched**. The value then comes back as a new store-credit card through the existing step (`POST /api/v1/pos/cards/store-credit/{refundId}`, `POS_CARD_ISSUE`). Without asking, behaviour is exactly as in 0746 (back to the card, up to what it paid, otherwise refused).
- **Why this solves the refusals:** a refund bigger than the card part, a card that has since been cancelled or expired, and a card that was re-issued can all be settled as store credit. **The drawer is not affected** (STORE_CREDIT is not cash), so this is the safe form of the mixed refund (option c in the 0753 note). If you would rather the card part go back to the card and only the rest become store credit in one step, say so; that is a further change.
- **Needs a customer on the sale** (store credit belongs to a customer); without one the refund is refused before anything is written.
- **A safeguard:** a gift-card sale **that has any completed STORE_CREDIT refund cannot be voided** (a void would put all the card money back as well and pay it twice). A card sale refunded only back to the card can still be voided as before.
- **Not built:** automatic issuing of the store credit in the same step (still a separate manager step, as in 0747); exchange of a card-paid sale; a screen.
- **Run:** nothing runnable here. **Not run (needs your Maven):** `PosCardRefundStoreCreditTest` (new), and **the existing `PosRefundVoidServiceTest`, `PosExchangeServiceTest`, `PosDispositionRefundTest`, `PosPaymentRecordingTest`**, because `processRefund` and `voidTransaction` changed. The new test sets the optional `cardRedeemer` field by reflection; if `PosService` has no field of that exact name the test will fail on that line and tell you so.

## 0755 — Numbered till slip for a gift card sale (G8, OD-13)

- **Migration V1356:** `pos_card_slip_counters` (one counter per business) and `pos_card_slips` (one slip per card; number unique per business; method CASH, CARD or EFT; amount above zero). Run twice cleanly.
- **Its own number series, `GCS-000001`**, separate from sale numbers `POS-…` and refund numbers `REF-…`, so a card sale never uses or disturbs one. The next number is taken with one atomic database statement, so two sales cannot get the same number (checked: 1, 2, 3 for one business, 1 for another, 4 back on the first). A sale that fails after taking a number rolls the number back with it, because it is in the same transaction.
- **What changes for the till:** the `POST /cards/sell` response gains `slipNumber` (null if slips are not wired). A retry of the same sale returns the same number and still never shows the code again. New `GET /api/v1/pos/cards/{id}/slip` (`POS_CARD_ISSUE`) returns the slip as ready-to-print HTML plus its number and print count. **Each call counts as a print and is audited; the second and later say REPRINT 1, REPRINT 2.** The first call is the original.
- **What the slip shows:** business name, address, phone, "GIFT CARD SALE", slip number, South African date and time, cashier, **the masked card only (the code is never printed)**, the card value, how it was paid, cash handed over and change for cash, or the reference for card and EFT. Text typed by anyone (business name, cashier, reference) is escaped so it cannot add markup.
- **It says nothing about tax.** No VAT line, no "tax invoice" wording, and it is not a tax invoice. A card sale is not goods and how it is treated is for your accountant; a tax invoice on request still goes through Invoicing (OD-13).
- **Also now stored:** the payment method, amount tendered, change and card or EFT reference of each card sale are kept on the slip, which closes the old gap that they lived only in the audit. They are still **not payment rows** and **not in the Ledger check**.
- **Not built:** screens to show or print the slip; a slip for store credit or a re-issued card; a reprint reason; a setting to turn slips off (they are made for every card sale).
- **Run:** V1356 ran twice on a scratch Postgres; uniqueness of card and of number, the method and amount checks, per-business numbering and the print-count update were exercised. A javac check of the slip rules passed (number format, markup escaping, cash and card layouts, REPRINT lines, no tax wording). **Not run (needs your Maven):** `PosCardSlipRulesTest`, the new cases in `PosCardSaleServiceTest`, the updated permissions test. `PosCardSlipService` (its SQL was tried by hand, the class never compiled), the new `PosService.businessHeader`, and the controller change have never been compiled.

## 0756 — Gift card screens, first part (G9)

- **Front end only, no server change.** A new **Gift cards** entry in POS & Stock (shown to anyone with `POS_CARD_ISSUE`, `POS_CARD_ADJUST`, `POS_MANAGE` or `POS_ADMIN`; each panel is further limited by the permission its route needs). It does nothing until the owner turns gift cards on, because the server refuses.
- **Sell a card** (`POS_CARD_ISSUE`): value, how it was paid, cash handed over (change shown) or the card-machine or bank reference. The reference box warns about a card number as the till does for sales. **The code is shown once, large, with a warning, and is held only in the open screen: not in storage, not in a data cache, not in a URL.** "Done" removes it. If the server says the sale was a repeat (a retry), the screen says the code cannot be shown again and to cancel that card and sell another. The slip can be shown and printed (a "Show slip" button; the first view is the original, later views say REPRINT).
- **Check a balance** (`POS_SELL`): type the code, see the masked card, balance, status in plain words and expiry. **The typed code is cleared after every attempt, success or refusal.**
- **What is owed** (`POS_CARD_ISSUE`, `POS_CARD_ADJUST`, `POS_MANAGE` or `POS_ADMIN`): the liability figures and a red warning if the entries and balances disagree. `POS_CARD_ISSUE` also gets "Expire cards past their date…", which needs a second confirming click and reminds that nothing is posted to the accounts.
- **Money typed is checked the way the server checks it, and a comma is refused.** I made the amount reader refuse a comma rather than guess, because a comma is a thousands mark to some people and the decimal mark to others, and a wrong guess would put 100 times too much on a card. (A test of mine caught this: my first version silently turned "1 250,00" into 125 000.) The message says to use a dot, for example 150.50.
- **Not built:** the card settings screen (turn on, lock numbers, limits, expiry months), the adjustment queue (ask, approve, refuse), paying with a card on the sale screen (the sale screen is untouched), giving a refund as store credit, loyalty screens, cancelling or replacing a card from the screen. These routes all exist on the server.
- **Run:** the POS and navigation front-end tests pass (40 files, 195 tests, including the new `posGiftCard.test.ts` and `PosGiftCards.test.tsx`), and `tsc --noEmit` is clean. **Not checked:** how it looks and feels in a browser (I have not seen it rendered), print output of the slip on a real printer, and the permission gating with a real login. Please open it once with a user who has `POS_CARD_ISSUE`.

## 0757 — Gift card screens, second part: settings and balance changes (G10)

- **Front end only, no server change**, added to the Gift cards page from 0756.
- **Gift card settings** (shown to `POS_ADMIN`): on or off, wrong codes before a lock, lock minutes, most one card may hold, most sold in a day, expiry months. **No built-in numbers**: blank means none, and the screen will not turn cards on without the two lock numbers (the server refuses too). Every check uses the server's wording; a comma in a money box is refused, as in 0756. The page says cards also need the code secret on the server and should stay off in a real business until their money reaches the accounts.
- **Balance changes** (shown to `POS_CARD_ADJUST`): looking a card up now offers "Ask to change this balance…" for an active card (change with a minus to take money off, and a reason). The queue lists what is waiting, newest first, with who asked and why, and **Approve** or **Refuse** (a note is needed to refuse). A person cannot approve their own request: the server says so and the screen shows its words. Approval reminds that nothing is posted to the accounts.
- **A fault found and fixed while testing:** after a refused approval the list reload cleared the error, so the person saw nothing. The reload now keeps the message.
- **Not built:** paying with a card on the sale screen; giving a refund as store credit from the screen; cancelling or replacing a card from the screen; showing a card's history; a list of approved and refused changes (the route has it); loyalty screens.
- **Run:** POS and navigation front-end tests pass (40 files, 206 tests); `tsc --noEmit` clean. **Not checked:** how it looks in a browser, or with a real login. Please open it with a `POS_ADMIN` user and a `POS_CARD_ADJUST` user.

## 0758 — Loyalty screens (L7)

- **Front end only, no server change.** A new **Loyalty** entry in POS & Stock (shown to `POS_LOYALTY_ADMIN`, `POS_SELL`, `POS_MANAGE` or `POS_ADMIN`; each panel is limited by the permission its route needs).
- **A customer's membership** (`POS_SELL` or `POS_READ`): pick a CRM customer with the same box the till uses. A member shows their status, points and latest ten entries in words ("Earned on a sale", "Taken back (refund or void)"). A non-member shows "is not a member" and, to someone who can sell, an **Enrol** button that says joining needs the customer's loyalty consent recorded in CRM first; if it is missing the server's reason is shown. `POS_LOYALTY_ADMIN` can **Withdraw** an active member with a reason (history is kept).
- **Settings** (`POS_LOYALTY_ADMIN`): on or off, and **points per rand**: blank means no earning, otherwise more than zero, at most 1000, with a dot and at most four decimals. A comma is refused. **No built-in rate.**
- **Points report** (`POS_LOYALTY_ADMIN`, `POS_MANAGE`, `POS_ADMIN`): last 7, 30, 90 or 365 days; members, points held, earned, taken back (and the percent), spent, expired, adjusted, and **a red warning if any member's balance disagrees with their entries**.
- **Nothing here says what a point is worth** (Q17 is open), and the page says points cannot be spent yet.
- **Not built:** spending points (L3, needs Q17), promotions (L5), points on the sale screen or the slip, a member list screen, an enrol-from-the-sale-screen shortcut.
- **Run:** POS and navigation front-end tests pass (42 files, 219 tests); `tsc --noEmit` clean. **Not checked:** the look in a browser, or with a real login and a real CRM customer with and without consent. Please try both once.

## 0759 — Pay a sale with a gift card on the sale screen (G11)

- **Front end only; no server change.** The server has accepted a GIFT_CARD tender since 0745; this is the button for it on the till.
- **A fifth payment button, GIFT CARD, shown only when the business has turned gift cards on** (the screen reads the card settings; if it cannot, because cards are off or the user lacks the right to read them, the button is simply not there and the till is exactly as before). Choosing it shows a code box and **Check balance**. The check is optional: if done and the card holds less than the total, Charge stays off and the screen says how much the card holds and that part payment is not on this screen yet. Without a check the server decides, and its reason is shown if it refuses.
- **The code:** typed only into this box, sent only inside the sale request, cleared after a sale and when another payment method is chosen. It is not stored anywhere in the browser. **The sale request keeps its Idempotency-Key, and I checked that the platform's key store keeps only the response, never the request**; the response carries the masked card, not the code. (The card-selling screen does not use an Idempotency-Key at all, because its response holds the new code.)
- **What the sale becomes:** as built in 0745, the server stores a VOUCHER payment whose reference is the masked card. The slip and receipt therefore say VOUCHER rather than "gift card"; I left that wording alone because VOUCHER covers other things too.
- **Refunds** need no screen change: the refund box sends no method, so a refund of a gift-card sale goes back to the card as in 0746. A store-credit refund screen is still not built.
- **Not built:** paying part by card and the rest another way on the screen (the server supports split legs; the till has no split screen at all), a card inside an exchange, showing the card's remaining balance after the sale.
- **Run:** POS and navigation front-end tests pass (43 files, 224 tests), including the new `PosGiftCardTender.test.tsx`; `tsc` clean. **`PosPage.tsx` itself has no test and was changed in six places** (a state pair, a settings query, the button list and width, the code box, Charge's enabling rule, the sale body). **Not checked:** how it looks, and a real sale with a real card. Please do both in a test business with cards turned on, including a card that holds too little and a wrong code.

## 0760 — Decisions note for the three blocked items

- **Documentation only.** Adds `POS_DECISIONS_NEEDED_2026-12-17.md`: Q4 (clearing accounts, for F2), Q17 (point value, for L3) and the promotion rule (L5), each with a recommended default and what stays off until answered. No code, no migration, nothing to run.

## 0761 — Refund a gift-card sale as store credit, on the refund screen (G12)

- **Front end only; no server change.** The server has handled a STORE_CREDIT refund since 0754 and the credit issue route since 0743.
- **Refund dialog:** a tick box "Give store credit instead of putting it back on the card" appears **only** when gift cards are on, the sale was paid by gift card (stored as VOUCHER) and it has a customer, and not while an exchange is being made. Untick (the default) and the refund is sent exactly as before, back to the card.
- **After the refund:** a small window explains the refund is recorded as store credit. A person with the right to issue cards (POS_CARD_ISSUE) presses **Issue credit now** and sees the new code **once**; closing the window loses it from the screen and it cannot be shown again. A person without that right is told someone with it must issue the credit; nothing is issued for them.
- **Known limits:** if the window is closed before issuing, the credit can still be issued later from the same server route, but there is **no screen for it yet**. Refunds of a VOUCHER sale that was not a gift card (another kind of voucher) would show the tick box too; the server then refuses it with its reason, which the dialog shows.
- **Run:** POS and navigation front-end tests pass (45 files, 230 tests), `tsc` clean, including new tests for the offer rule and the issue window. `PosPage.tsx` itself has no test and was changed in seven places. **Not checked:** how it looks, and a real refund. Please try one in a test business: a card-paid sale with a customer, refunded as store credit, then the credit issued.

## 0762 — Cancel or replace a gift card from the screen (G13)

- **Front end only; no server change.** The server has had `/cancel` (POS_CARD_ISSUE) since 0741 and `/reissue` (POS_CARD_ADJUST) since 0742.
- **Where:** under a card found in Gift cards → Look up. **Cancel this card…** (needs POS_CARD_ISSUE; not for a cancelled or expired card) and **Replace this card…** (needs POS_CARD_ADJUST; active cards only). Each asks for a reason, says what will happen to the balance, and needs a second press to confirm. The screen mirrors the server's rules to give a quick message; the server still decides.
- **Cancel** takes off what remains and the amount is reported as cancelled (as built in 0741), not lost. **Replace** cancels the old card and makes a new one for the same balance and expiry; the new code is shown once, then gone from the screen.
- **After either,** the look-up shows the old card as cancelled with a zero balance. That zero is set by the screen after the server said yes; look the card up again to see the server's own figure.
- **Run:** POS and navigation front-end tests pass (46 files, 237 tests), `tsc` clean, with new tests for the two rules and the buttons. **Not checked:** how it looks, and a real cancel or replace. Please try both in a test business.

## 0763 — Store credit waiting to be issued, and two fixes found on the way (G14)

- **New route** `GET /api/v1/pos/cards/store-credit/waiting` (POS_CARD_ISSUE): completed refunds given as store credit, with a customer, that no card has been made for, **oldest first, up to 100**. It shows no codes. A refund that was part of an exchange is left out.
- **Screen:** Gift cards → "Store credit waiting to be issued" (shown to people who can issue cards). **Issue…** opens the same window as the refund screen; the code is shown once; the list reloads on close.
- **Fix 1 (a real gap, found while building this):** `issueForRefund` did not refuse a refund that was part of an **exchange**. An exchange settles its returned items as STORE_CREDIT against the new sale, so issuing a card for it would have paid the customer twice. It is now refused with "That refund was part of an exchange; its value was used on the new sale". Nothing in the screens led to this, but the route accepted it by id.
- **Fix 2 (a compile error in tests I wrote earlier):** `PosCardControllerPermissionsTest` (16 pairs) and `PosLoyaltyControllerPermissionsTest` (11 pairs) used `Map.of(...)`, which Java limits to 10 pairs, so neither would have compiled. Both now use `Map.ofEntries`. Because these tests were never run, **the Maven run could not have got past test compilation until this patch is applied.** I scanned all test and main files for any other `Map.of` over 10 pairs and found none.
- **Tests added:** an exchange refund is refused and no card is made; the waiting list returns the refund without a code; the permission table lists the new route; front-end tests for the panel (list and issue, empty, load refused).
- **Run:** front-end tests pass (47 files, 240 tests), `tsc` clean. The Java files were only **syntax-checked** with javac (no errors other than missing Spring and project classes, which this workspace does not have). **The new JPQL and everything in the Java tests are unrun**; the owner's Maven is the check. Not seen on a screen.

## 0764 — Say how to exchange a card-paid sale (G15)

- **One sentence of server text; no logic changed.** The refusal for an exchange of a gift-card sale used to say "cannot be exchanged yet; ask a manager". It now says to refund the sale (back to the card, or as store credit), then ring up the new items and pay with the card. The words "cannot be exchanged" are kept, which is what `PosCardRedeemerTest` checks.
- **Decision recorded, not a build:** I am not building a one-step exchange of a card-paid sale, nor a gift card as the difference payment in an exchange. See G15 in the design note for why. Tell me if you want it anyway.
- **Run:** nothing. A string change in a Java file; the test that reads it is unrun in this workspace.

## 0765 — Where a sale on account's invoice stands (A4, finished)

- **New route** `GET /api/v1/pos/transactions/{id}/invoice` (POS_MANAGE), read-only. It reads the linked invoice from Invoicing **at the moment of asking** (the existing `findInvoiceSummaries`, no Invoicing change) and returns its number, status, total, paid, credited and **owing** (total less paid less credited, never below zero). **POS stores nothing new**: no balance, no copy.
- **Never an error for a missing read:** a sale with no linked invoice answers with its own state; if Invoicing cannot be read, or the invoice is missing there, the answer keeps the link and number and carries a plain note.
- **Screen:** an **Invoice status** button in an expanded **account** sale in the Sales list, for POS_MANAGE only. It reads when pressed and shows one line, for example "Invoice INV-7 · Issued · R10.00 still owed".
- **Run:** a javac check of the owing rule (4 cases, pass); **Java files syntax-checked only** (no errors other than missing Spring and project classes). New Java tests (service: reads paid and credited, no linked invoice never calls Invoicing, unreadable and missing invoice give notes; rule: owing) and the permission-table row are **unrun**. Front end: 48 files, 246 tests pass, `tsc` clean. **`PosPage.tsx` changed in two places and has no test of its own.** Not seen on a screen.
- **Status words:** the screen words for DRAFT, ISSUED, PART PAID, PAID and CANCELLED are my reading of Invoicing's statuses; any other word is shown as it is. Please check them against what Invoicing really returns.
- **Still open:** A5 (Q8), A6 and D1 (Invoicing changes).

## 0766 — A sale carries the till's own id, so a repeat can never make a second sale (O1)

- **Why now:** this is the foundation for offline selling (O1 in `POS_OFFLINE_UPDATE_2026-12-17.md`), and it also protects online: a sale that timed out and was sent again, after the platform's idempotency filter has forgotten the key, would have made a second sale.
- **Migration V1357:** `pos_transactions.client_transaction_id` (nullable, not blank) and a unique index per business where it is present. Run twice on a scratch database; the checks refused a repeat in one business, accepted the same id in another business, accepted any number of sales with no id, and refused a blank id.
- **Server:** `ProcessSaleRequest` gained an optional `clientTransactionId`; the old constructor with ten fields is kept, so every existing caller compiles unchanged. A sale sent with an id that is already saved **returns the saved sale and makes nothing new**. That check is the very first thing the sale does, **before** stock, gift cards or the shift are touched, so a repeat cannot take a second card payment or issue stock twice. An id must be 8 to 64 letters, digits, dashes or underscores (a UUID fits); anything else is refused with that message. A sale sent with no id behaves exactly as before. `PosCardTender`'s rewritten copy of the request now carries the id too.
- **Till:** every sale is sent with the same key it already used as its Idempotency-Key (new and shared hook method `key()`), renewed after a success as before.
- **Known limits:** (1) a repeat returns the first sale **even if the second send differs** (different items, say); the id is the identity, as with the Idempotency-Key. (2) Two copies sent at the very same moment: the database index stops the second, which fails and rolls back, and a retry then finds the first. (3) After a repeat the controller still runs its after-sale steps (draft invoice, loyalty points); both are already duplicate-proof by their own keys, but I have not run that. (4) Exchange sales and offline sales do not use this yet.
- **Run:** javac check of the id rule (7 cases pass); front end 49 files, 252 tests pass, `tsc` clean; **Java files syntax-checked only**. New Java tests (id rule; repeat returns the first sale and saves nothing; a malformed id is refused first) are **unrun**. **Please run the full POS Java tests** (the request record changed shape) **and check one thing in a browser: that a normal sale still works** and that a JSON body without the new field is accepted.

## 0767 — Offline questions added to the decisions note

- **Documentation only.** `POS_DECISIONS_NEEDED_2026-12-17.md` now also covers Q21 to Q25 (offline) with a recommended answer for each, says which two (Q22, the allowance, and Q24, the price-download age limit) need numbers from the owner and **gives no figure for either**, and ends with one list of everything waiting on the owner (Q4, Q17, promotions, offline, Q8). No code, no migration, nothing to run.

## 0768 — HandyFlow POS desktop app, first version (`HandyFlow-Apps/handyflow-pos-desktop`)

- **New app**, next to `clinic-desktop`: Tauri 1 + React 18 + TypeScript + Vite, Windows first. A till for shops and kiosks that uses the existing POS API. See its `README.md` for what it does, how to build it and its limits.
- **Does:** sign-in (token in memory only), open and close a shift, sell for cash, card or EFT (card and EFT as a recorded reference only; a reference that looks like a card number is refused), touch tiles, search, USB barcode scanner, server pricing of the cart, recent sales with reprint and refund, slips by system print or direct ESC/POS (80 or 58 mm), cash drawer pulse with a cash sale's slip (off until switched on), and **cash-only offline selling** with a queue.
- **Offline (OD-15, first release):** off until the owner sets a till code and every limit; cash only; no customer, discount or changed price; prices from the last download with an age limit; queued sales carry the sale id from 0766, so a repeat or a dropped connection can never make a second sale; a refused sale is shown with the server's reason and can be retried or set aside with a logged reason.
- **Limits, stated in the README:** the server has no offline support yet (O2 to O7), so offline sales get their arrival time, a stock shortage refuses the sale instead of raising an exception, and the owner's limits are kept on the till, not enforced by the server. No account sales, gift cards, loyalty, discounts, customers, exchanges or stock screens in this version. No "no sale" drawer button, on purpose.
- **Run:** 42 front-end tests pass (cart and totals, money, scanner, ESC/POS and slip layout, offline rules, queue, price list, payment-reference guard, and the till screen: a cash sale, a refused card number, short cash, a dropped connection queued under the same id, offline refused when off); `tsc` clean; the web bundle builds. The Rust printer-path rules (2 tests) pass standalone. **The Tauri shell was not compiled** (no GTK or Windows tooling here), and the printer, drawer, scanner, touch screen, installer, sign-in and CORS against your server, and the screens' look are **not checked**. The server's CORS list must allow `tauri://localhost` and `https://tauri.localhost`.
- **Also found:** `HandyFlow-Apps/clinic-desktop` has `node_modules` committed in git (including `.env`). Not touched.

## 0769 — POS desktop app: sale types (stage A)

- **Added to `handyflow-pos-desktop`:** customer link (CRM search), account sales, split payments, gift card tender with balance check, per-line discounts, hold and recall, and cash drop / paid-out / paid-in on the shift screen. Each is online only; the offline rules still refuse a customer, discount, split or non-cash sale.
- **Rules kept on the till (the server checks again):** a split must add up exactly to the total, cash may be over-tendered, other parts need a reference and a reference that looks like a card number is refused; an account sale needs a customer; a gift card needs a code and, once checked, enough balance; a discount above the owner's limit needs a manager or admin when price control is on; a paid-out needs a reason. Gift card codes are not logged or stored on the till. Gift cards and cash movements show only when the business has them on.
- **Server:** no change. Uses existing routes (`/pos/sell` with `splitPayments` and `customerId`, `/pos/customers/search`, `/pos/cards/lookup`, `/pos/cards/settings`, `/pos/settings`, `/pos/cash-sessions/{id}/movements`).
- **Run:** 58 front-end tests pass (new: payment building for every mode, discount cap, hold store, movement rules, and till screens for split, account without customer, discount cap, hold and recall, and the cash movements section); `tsc` clean; the web bundle builds. **Not checked:** the screens' look on a real touch screen, and any of it against your server. Gift cards stay off in a real business until Q4 and F2 are done.
- **Still to come:** management screens (B), lock and kiosk (C), disk-based offline queue and device id (D), server offline slices O2 to O4 and O7 (E). Exchanges are not planned for the desktop till.

## 0770 — POS desktop app: management screens (stage B)

- **Added:** a **Manage** tab in `handyflow-pos-desktop`, shown to users with POS_READ: today and month sales, Z-report for any of the last 20 shifts, stock list (find by name, SKU or barcode; low stock only, most short first), and sales by till or cashier for a date range (default last 7 days, at most 366, checked on the till before asking).
- **Read only.** It uses existing routes (`/pos/summary`, `/pos/cash-sessions`, `/pos/cash-sessions/{id}/z-report`, `/pos/stock`, `/pos/stock/low`, `/pos/reports/sales-by`); the server still decides what each user may see. No server change.
- **Limits:** online only; the Z-report is on screen, not printed; the stock list loads up to 500 rows.
- **Run:** 67 front-end tests pass (new: range and stock helpers, and the five Manage screens including the offline and backwards-range cases); `tsc` clean; bundle builds. Not checked against your server or on a touch screen.

## 0771 — POS desktop app: unattended behaviour (stage C)

- **Added:** lock screen (button and idle timer), same-account unlock with the password re-entered and a 30-second hold after five wrong tries, a "someone else is taking over" path that clears the sale on screen but keeps unsent offline sales and held sales, kiosk setting (full screen, right-click menu off), and an "Unattended use" settings section (POS_ADMIN only).
- **Controls:** while locked, the bar and screen are inert and barcode scans are ignored (a test fails if that guard is removed). The password is sent once and not kept; the lock keeps the sign-in, and unlocking swaps in a fresh token. A different account cannot unlock someone else's till.
- **Not done, on purpose:** the updater, because it needs the owner's signing key and download address; none were invented. Kiosk is not a Windows lock-down (README says what to add).
- **Server:** no change.
- **Run:** 79 front-end tests pass (new: lock rules, lock screen, idle timer with fake clock, scan ignored while locked); `tsc` clean; bundle builds. **Not checked:** the full-screen call and its `window.setFullscreen` permission in `tauri.conf.json` (the shell is still uncompiled), and the lock on a real touch screen.

## 0772 — POS desktop app: offline data on disk, till id (stage D)

- **Changed:** unsent offline sales, the slip counter, held sales, the price list and the business heading move from the browser's storage to one data file in the app's data folder (new Rust commands `store_read`, `store_write`, `store_set_aside` in `src-tauri/src/store.rs`). Writes are atomic (temp file, flush, rename) with the previous good copy kept as `till-data.bak.json`. Outside the Tauri app (plain browser, tests) the browser's storage is still used.
- **Safety rules:** an offline sale's slip is handed over only after the data is flushed to disk, and a failed save is shown to the cashier in words; an unreadable main file is set aside (kept) and the backup used, and the backup is never overwritten by a bad file; if the data cannot be opened or the first migration cannot be written, the till refuses to start and the old browser copy is left untouched; migration checks read-back before removing the old copy.
- **Also:** adding the same sale id to the queue twice now keeps one entry; each till gets a stable id (`till-…`) shown in Settings, ready for the server's device register (stage E, not sent anywhere yet); Settings shows where the data is kept.
- **Not done:** settings (server, till code, offline limits) are still in the browser's storage, so clearing it would lose the till code; several tills are separate installs, and the server does not yet check till codes are different (stage E).
- **Run:** 88 front-end tests pass (new: the disk store with a fake file: restart, migration once, migration refused when the disk fails, backup recovery, bad-contents refusal, failed and recovered saves, write joining, till id; the queue dedupe); 4 Rust tests of the file logic pass standalone (`rustc --test`); `tsc` clean; bundle builds. **Not checked:** the Tauri commands themselves and the `path_resolver` data folder (the shell is still uncompiled), a power cut during a write, or a real disk-full.

## 0773 — Offline selling, server side: settings, tills and log table (O2)

- **Migration `V1358`** (re-runnable): `pos_offline_settings` (no row = off; a database check refuses `enabled` unless all four limits are set), `pos_offline_devices` (unique till id and unique short code per business; revoked needs a reason), `pos_offline_log` (the table O4 writes to; not used yet).
- **Routes** `GET/PUT /pos/offline/settings`, `GET/POST /pos/offline/devices`, `POST /pos/offline/devices/{id}/revoke` with the authorities in `POS_API_CONTRACT.md`. Existing authorities only. Register and revoke and every settings change are audited. A revoke needs a reason and works once.
- **Rules (`PosOfflineRules`):** code is 2 to 8 letters or digits (same as the till app); limits must be positive; one sale may not be allowed to exceed the whole amount a till may hold; switching on needs the four limits. **No number is chosen for the owner** (Q22, Q24 remain open); the optional price tolerance and clock skew checks stay unset until the owner sets them.
- **No behaviour change:** no sale, price or stock path reads any of this yet.
- **Run:** the rules pass in a javac harness (all cases from `PosOfflineRulesTest`); `V1358` ran twice on a scratch database and its checks behaved (on without limits, zero count, tolerance over 100, duplicate code, duplicate till id, revoked without reason, bad log result all refused; the same code in another business accepted). **Not run:** `PosOfflineServiceTest`, `PosOfflineControllerPermissionsTest` and the Spring wiring (no Spring or JUnit jars here); syntax-checked only. Please run them with your Maven tests, plus `ArchitectureVerificationTest`.

## 0774 — Offline selling, server side: price list download (O3)

- **New route** `GET /pos/offline/snapshot` (POS_SELL, read only) with an optional `since` version. Refused unless offline selling is on with every limit set, so a business that has not turned it on hands out nothing.
- **Content:** sellable items (catalogue item with a price above zero) with price, VAT rate, tax class, barcode, SKU and stock now; `pricesIncludeVat`; the owner's age limit; a version stamp that ignores stock quantities. Items without a catalogue link or a price are counted in `skipped`, not sent.
- **Same numbers as a sale:** the VAT rate and class use the till's own lookups (`PosService.vatInfoFor`, `pricesIncludeVatFor`: two small public methods, no change to any existing method), including the company VAT setting.
- **Cap:** 5000 items. More is refused with a message, not truncated. This is a technical limit I chose so a download stays small; tell me if your catalogue is larger.
- **No behaviour change:** nothing calls the route yet. The desktop app keeps building its own list; switching it to this route is a later step.
- **Run:** the version and sellable rules pass in a javac harness (order and scale independent, changes on price, rate, class, inclusive setting, items). **Not run:** `PosOfflineSnapshotServiceTest`, the permissions test and the Spring wiring (no Spring or JUnit jars); syntax-checked only.

## 0775 — Offline selling, server side: receiving offline sales and the exception list (O4)

- **Migration `V1359`** (re-runnable): `payload` on the offline log; unique indexes so a sale id is accepted once and has at most one open exception.
- **Routes:** `POST /pos/offline/sync` (POS_SELL), `GET /pos/offline/exceptions` and `POST /pos/offline/exceptions/{id}/dismiss` (POS_MANAGE). Contract in `POS_API_CONTRACT.md`.
- **How a sale is judged (`PosOfflineSyncRules`, pure):** device and offline switch first; then a sale already received (DUPLICATE, original returned); then bad input and anything not plain cash (REJECTED); then everything that needs a person (EXCEPTION, all reasons listed). A clean sale goes through the **ordinary sale route** under its own id, so VAT, price control, stock and the shift work exactly as for an online sale, and the O1 id makes a repeat harmless.
- **Never lost:** each sale is answered on its own; the sync is deliberately not one transaction, so a refused sale cannot roll back the log or the others. A sale the server cannot save (including an unexpected error) is kept in the log with its items and prices. The kept copy never holds a payment reference, card, customer or split. The error text of an unexpected failure is not sent to the till.
- **Differences from the design, on purpose (see `POS_OFFLINE_UPDATE_2026-12-17.md`):** exceptions are held, not saved as sales; nothing posts a held exception yet (dismiss only records that a manager dealt with it, and moves no stock or cash); short stock is held (forcing it through is O7); the saved sale carries arrival time.
- **Owner numbers:** none chosen. The price tolerance and clock limit checks run only if you set them.
- **No behaviour change** for any business that has not switched offline selling on and registered a till. The desktop app does not call this route yet.
- **Run:** the result rules pass in a javac harness (all `PosOfflineSyncRulesTest` cases, using the real `PosSaleRules` id rule); `V1358` then `V1359` (twice) ran on a scratch database and the indexes behaved (second accept refused, repeats allowed as DUPLICATE, second open exception refused, a new one allowed after a decision, other business unaffected). **Not run:** `PosOfflineSyncServiceTest`, the permissions test and the Spring wiring (no Spring, JUnit or Mockito jars here); syntax-checked only. Please run them with your Maven tests, plus `ArchitectureVerificationTest`, `AuthorityCatalogueCoverageTest` and the existing POS sale tests.

## 0776 — Offline selling, server side: short stock no longer loses an offline sale (O7)

- **Change to the core sale path, kept additive:** `PosStockPort` gets a four-argument `checkSale(..., List<String> shortages)`. With `null` (every ordinary sale) it behaves exactly as before and the three-argument method is untouched in effect (it now calls the four-argument one with `null`). With a list, a short item is written to the list (same wording as the refusal) instead of refusing, and the sale is issued allowing the balance to go below zero. `PosService.processOfflineSale` is the only caller that passes a list; `PosService` still calls the three-argument check for ordinary sales, so existing mocks and tests see the same calls.
- **Sync (O4) changed accordingly:** an offline sale that is short of stock is **saved** (it happened), the answer says so, and `pos_offline_log.stock_note` (**`V1360`**) holds what was short. The exceptions list also returns these notes; a manager can dismiss one once stock has been dealt with (no stock change is made by dismissing). This **replaces** the earlier O4 behaviour of holding a short-stock sale as an exception.
- **Why:** your OD-15 decision says an offline sale is a pending inventory movement and a shortage is never turned into a refusal of a sale that already happened. **A negative stock balance is the result**, in the business's own stock or in Supply Chain, and someone has to correct it; that is what the note is for.
- **Not built:** the stale-stock marker on the till screen (it needs the desktop client of the price list).
- **Run:** `V1360` ran twice on a scratch database. **Not run:** the new `LegacyPosStockTest` and `SupplyChainStockTest` cases, the updated `PosOfflineSyncServiceTest`, and any existing POS sale test (no Spring, JUnit or Mockito jars here); syntax-checked only. **Please run the existing POS sale, refund, void, exchange and stock-port tests with your Maven run: this patch edits `LegacyPosStock`, `SupplyChainStock`, `PosStockPort` and `PosService`.**

## 0777 — Desktop till: offline sync, server limits, server price snapshot, stock hint

- **Sends held sales through `/pos/offline/sync`** (when this till has offline selling on): batches of 50, one answer per sale. ACCEPTED/DUPLICATE are sent; EXCEPTION becomes **HELD** (the server holds it for a manager; it stops counting against this till's limits); REJECTED, or a sale the server gave no answer for, becomes FAILED with the reason (try again, or set aside with a reason as before). No answer at all stops the run and changes nothing. With offline selling off on the till, the old one-sale-at-a-time send is used unchanged.
- **Server limits win:** once the server's offline settings have been fetched (and kept on disk), the till works to them. It can never be more generous than the server. This till's own switch can still turn offline off for this till alone. Until the server has been asked, the till's own settings stand as before. Nothing is hard-coded or suggested.
- **Price snapshot:** when the server says offline selling is ready, prices come from `/pos/offline/snapshot` (asking `since` the held version; "unchanged" only renews the download time). Otherwise the ordinary download. A refused snapshot falls back to the ordinary download; a dropped connection does not.
- **Stock hint (the stale-stock marker, O7):** offline, each tile shows the last known stock with its download time, and a cart line warns "Stock may be short... The sale still goes ahead" when the cart is more than that. It never blocks a sale (OD-15).
- **Settings:** "Check with the server" (anyone) and "Register this till with the server" (POS_ADMIN, uses this till's id and short code).
- **Unsent sales screen** shows Held and the server's note on a saved sale (e.g. stock was short).
- **Not built:** the shift id is not sent; the till does not show held exceptions' later decisions; settings still live in browser storage.
- **Run:** desktop tests (119 pass, including mutation checks that fail when the server-limit rule, the HELD rule or the sync routing is broken), `tsc`, `vite build`. **Not run:** against a real server (needs the O2 to O7 server patches 0773 to 0776 applied and run through Maven first), on a touch screen or in the Tauri shell. CORS must allow the app's origin.

## 0778 — Desktop manager screens: offline limits, tills, held sales

- **Manage → Offline** (new tab in the desktop app), three parts:
  - **Offline limits** (read: POS_READ; change: POS_ADMIN): the owner's limits and the on/off switch, with the server's own checks repeated so a mistake is caught before sending (the server still decides). Blank optional fields are sent as nothing, never zero. **No number is suggested or filled in.** The four limits (the 0773 rule) are needed before it can be switched on.
  - **Tills allowed to sell offline** (list: POS_MANAGE; register and stop: POS_ADMIN): code, name, last sent, state. Stopping a till needs a reason (up to 200 characters). Registering takes the till's id (shown on that till under Settings) and a short code.
  - **Offline sales needing a decision** (POS_MANAGE): held sales (**not saved**; the cash was taken at the till, so check it and enter the sale again if right), and sales saved with stock short (stock is below zero and needs correcting). Shows the reason, stock note and the items kept. "Record decision" needs a note (1 to 300 characters). **It records that someone dealt with it; it changes no sale and no stock** (the screen says so).
- **Not built:** posting a held sale from this screen (the server has no such step yet), stock correction from this screen, a history of past decisions, a screen for the offline log of accepted sales.
- **Run:** desktop tests (139 pass; mutation checks show that dropping the administrator gate or the note rule fails a test), `tsc`, `vite build`. **Not run** against a real server or on a touch screen.

## 0779 — Post a held offline sale (O9), server and manager screen

- **Server:** `POST /pos/offline/exceptions/{id}/post` (POS_MANAGE). A manager posts a held sale as the till made it: cash, the till's own prices and quantities, in the till's open shift, under the sale's own id (O1), so it can never be made twice. Needs a note (1 to 300 characters). Refused in words when the sale is not held, already decided, from an unknown or stopped till, already exists, unreadable, or the ordinary sale route refuses it (no open shift, price control); the sale then stays held. **No control is widened:** price control is not overridden. Short stock does not stop it (OD-15): the sale is saved, stock goes below zero, and the shortage is returned and kept as a stock note. The log records who posted it, the note and the sale; the audit trail records it.
- **Rebuild rules** (`PosOfflinePostRules`): only a cash sale of items can be rebuilt (all the log ever keeps); unreadable or odd lines are refused rather than guessed.
- **Desktop:** Manage → Offline shows "Post this sale" on a held sale (not on a refused or stock-short one), using the same note box.
- **Changed wording:** earlier notes said posting a held sale was not built. It is now. Dismissing still only records a decision.
- **Run:** the rebuild rules ran for real against Jackson (17 checks pass). Desktop tests 143 pass, `tsc`, `vite build`. **Not run (no Spring, JUnit or Mockito here):** the new `PosOfflineSyncServiceTest` cases, `PosOfflinePostRulesTest`, the controller permission table (now 10 routes); syntax-checked only. Not run against a real server.
- **Your call:** posting needs POS_MANAGE, the same as dismissing. It puts money into a shift, so you may want POS_ADMIN. One word from you changes it.

## 0780 — Desktop till sends its shift id with offline sales

- The till remembers the shift it last knew to be open (from the shift screen and the 15-second connection check) and stores it on each queued offline sale as a separate field, **never inside the sale body**, so the ordinary sale route never sees it. The offline sync sends it as `cashSessionId`.
- **Effect:** a sale made in a shift that was closed by the time it arrives (for example closed from another device) is **held for a manager** (the server's existing "shift is closed or not the open one" rule) rather than landing in a later shift. A manager can then post it (0779). This is the Q25 recommendation, which you have not answered; it follows from sending the id and is not a new server rule. A till that never knew its shift sends none and behaves as before.
- **Not built:** the till does not stop selling offline when it believes its shift is closed.
- **Run:** desktop tests 148 pass (mutation check: dropping the shift id fails a test), `tsc`, `vite build`. Not run against a real server.
- **O8 (loyalty earn on sync) not built:** offline sales are cash only with no customer, so no member exists to earn. It would need a decision to allow a customer offline, and Q17 and Q4 first.

## 0813: verification checklist (docs only)

`docs/RELEASE-VERIFICATION-CHECKLIST-2026-12-17.md` covers patches 0654 to 0812 for POS, Supply Chain, Security and Agriculture: apply order, the Maven commands, the migrations to watch (V1317 to V1363), the one required setting, role changes to make, behaviour that changed on purpose, the web and app runs, and what is still open. It changes no code. Nothing was run to write it; the commands are suggestions from the repo layout.

## 0814: first real compile, one error fixed

The owner's first `mvn spring-boot:run` (9,627 source files, Java 21) stopped on one compile error in `PosService.java` line 787: a lambda used `refundMethod`, which the code reassigns to `"VOUCHER"` for a gift-card sale, so it cannot be captured. The lambda now reads a final copy (`chosenMethod`) made at that point. The value is the same, so no behaviour changes. This was the only error javac reported for the main sources.

- **Why it was missed:** the workspace that wrote the code has no Spring or Lombok jars, so it was only syntax-checked, and this error is only found by a full compile.
- **Not yet known:** whether the test sources compile (`mvn spring-boot:run` also compiles them; they were never compiled before), and whether anything fails when the app starts or the tests run.

## 0815: test compile errors fixed (7 errors in 4 files)

After 0814 the main sources compiled (9,627 files). The owner's next run then compiled the tests (2,414 files, never compiled before) and found seven errors, all in tests written without a compiler. Test code only; no production code changes.

- `AgFarmAccessControllerTest` (4): two test methods were named `get` and `put`, which hid the static `get(...)` and `put(...)` request builders. Renamed `readsTheList` and `setsTheList`.
- `PosCardSaleServiceTest` and `PosRefundVoidServiceTest` (2): `containsEntry` does not compile against a `Map<String, ?>`. The captured map is now copied into a `Map<String, Object>` first. The checks are the same.
- `PosLedgerReconServiceTest` (1): `List.of(oneArray)` spreads the array as varargs, giving a `List<Object>`. Now `List.<Object[]>of(...)`, as the other cases in the file already were.
- **Not yet known:** whether anything else fails once the test compile passes (the tests have not run), and Spring startup and Flyway.

## 0816: stock count migration no longer fails on the old V86 tables

The owner's first start-up (compile and tests now pass) applied V1317 to V1348, then stopped at **V1349** (Supply Chain stock counts): `column "count_id" does not exist` at line 73, after warnings that `sc_stock_counts` and `sc_stock_count_lines` already existed.

- **Cause:** migration V86 (the original Supply Chain module) already created tables with those names in an older layout (`stock_count_id`, `count_date`, other statuses). `CREATE TABLE IF NOT EXISTS` skipped them, so the new indexes had no `count_id` to index. No code used the old tables; only the new count entities map these names. My scratch database never had V86's tables, which is why it passed here.
- **Fix (in V1349 itself, which has not been recorded as applied anywhere that matters):** a guarded step at the top. If the old layout is present (the lines table has a `stock_count_id` column), both tables are renamed to `sc_stock_counts_v86` and `sc_stock_count_lines_v86`, then the new tables are created as before. **Nothing is dropped**, whether or not the old tables hold rows. A database without the old tables, or one already moved, is untouched.
- **Checked:** on a scratch Postgres 16 with the V86 tables built from the real migration text, with an old row in them. The original V1349 failed with the owner's exact error; the fixed one succeeded, kept the old row under the `_v86` name, created the new tables with `count_id`, and succeeded again on a second run. It also succeeded on a database with no old tables.
- **Also checked:** every table created in V1317 and later against every earlier migration. Only these two names clash, so no other migration has this problem.
- **Not run:** the whole migration chain from scratch, or the app against your copy of the data. Your next start-up will show the next finding, if there is one.
- **For you:** the two `_v86` tables can be dropped once you are sure nothing in them is wanted. Nothing reads them.
