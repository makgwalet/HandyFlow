# POS — existing state audit (Phase 0)

Date: 2026-12-15. Branch `feat/theme-token-phase0` at `4a44ef01`. Read-only: no POS code was changed. Every finding names the file and line (lines as of this commit). "Not verified" means I did not run or read it, not that it is fine.

## 1. What exists, in numbers

| Item | Count / size | Where |
|---|---|---|
| Java files | 47 (1 controller, 2 services, 9 entities, 8 repositories, 24 DTOs) | `platform/.../pos/` |
| Main service | `PosService.java`, 1,396 lines, does everything | `pos/application/internal/` |
| Endpoints | 26 under `/api/v1/pos` | `PosController.java` (288 lines) |
| Tables | `pos_stock_items`, `pos_stock_movements`, `pos_transactions`, `pos_transaction_items`, `pos_purchase_orders`, `pos_purchase_order_items`, `pos_stock_adjustments`, `pos_adjustment_items`, `pos_cash_sessions`, `pos_settings` | `V41`, `V55`, `V219` |
| Permissions in use | `POS_READ`, `POS_SELL`, `POS_MANAGE`, `POS_ADMIN` | controller `@PreAuthorize` |
| Permissions defined but **not used** | `POS_CASHIER`, `POS_REFUND` (created in V55, listed in V590 metadata, never checked) | `V55:91-100`, `V590:378-381` |
| Front end | `pages/pos/PosPage.tsx` (1,858 lines, one component) and `PosSettingsPanel.tsx` (180) | `handyflow-web/src/pages/pos/` |
| Tests | 1 class, 7 tests, line-total arithmetic only | `PosTransactionItemCalculationTest` |
| Module price | 399.00 per month in the catalogue row | `V41` (`module_catalogue`) |
| Entitlement | `/api/v1/pos/` maps to module `pos` | `ModuleEntitlementPaths.java:40` |

Module boundary (`pos/package-info.java`): may use `shared`, `catalogue`, `notifications`, `accounting`. The service also reaches `billing.Seams` by full name (`PosService.java:81`); `billing` is not in the list. Whether the architecture test flags it was not checked (the 2026-12-10 full build listed other modules, not POS, in what I read).

## 2. What works, with evidence

| Capability | Evidence | Rating |
|---|---|---|
| Sale with stock check and deduction | `processSale` `PosService.java:217-361`; movement row per line `:340-350` | Implemented, unsafe (see §3) |
| Split payment (sum must equal total) | `:325-331` | Implemented; amounts only, no provider |
| Line snapshot of name, SKU, price, VAT rate | `PosTransactionItem.create` and `pos_transaction_items` columns | **Good**: history does not follow catalogue changes |
| VAT rate per item from Catalogue, with exempt flag | `resolveVatRate` `:1121-1127`, `V55` `vat_exempt` | Good |
| Void with reason, stock restored, transaction kept | `voidTransaction` `:509-546` | Implemented, with defects (F-08) |
| Refund against original, cumulative quantity checked | `processRefund` `:367-490`, `getAlreadyRefundedQty` | Implemented, with defects (F-06, F-07) |
| Cash session open, close, variance, tolerance alerts | `openCashSession` `:129`, `closeCashSession` `:148`, `evaluateCashVariance`, `pos_settings` | Implemented, tenant-wide only (F-10) |
| Z-report | `getZReport` `:610` | Implemented |
| Barcode lookup | `lookupByBarcode` `:741` | Implemented |
| Stock items, movements, adjustments (draft then apply), purchase orders and receiving | `PosController` `:106-259` | Implemented; duplicates Supply Chain (F-04) |
| Low-stock alert on crossing the threshold only | `:355`, `notifyLowStock` | Good |
| Posting to the ledger once per event | `accountingFacade.postOnceOrRecord(... PostingKeys.of("pos","session-closed", id))` `:1008` | Idempotent key present |
| Tenant scoping on repositories | Repositories take `TenantId`; services pass it | Good (session-sum queries take a session id already checked for the tenant) |

## 3. Findings

Severity: **S1** can lose or misstate money or stock now; **S2** wrong for real trading; **S3** gap against the brief.

| ID | Sev | Finding | Evidence |
|---|---|---|---|
| F-01 | S1 | **The server trusts the browser for price and discount.** `unitPrice` ("override catalogue price if set"), line `discountPct` and `transactionDiscountPct` come from the request and are used as sent. No check against Catalogue, no limit, no permission beyond `POS_SELL`. Any cashier can sell at any price or discount by editing the request | `ProcessSaleRequest.java` (`unitPrice` comment), `PosService.java:283-285` |
| F-02 | S1 | **No duplicate protection on sale.** The platform's `Idempotency-Key` filter is opt-in per request and the POS screen never sends the header. Numbering is `max+1` read then insert; two simultaneous sales get the same number and one fails with a database error instead of being queued. No unique key per client submission | `IdempotencyKeyFilter` (opt-in), `PosPage.tsx` (no header), `:249-251`, `uq_pos_txn_number` |
| F-03 | S1 | **Stock can be oversold or lost under concurrency.** Check "available >= qty" and the deduction are separate steps with no row lock and no `@Version`; two tills can both pass the check. `qty_reserved` exists but nothing sets it | `:236-248`, `:336-350`; no `@Version`/`@Lock` anywhere in `pos/` |
| F-04 | S1 | **POS owns a second stock system.** `pos_stock_items`, `pos_stock_movements`, `pos_stock_adjustments`, `pos_purchase_orders` run beside Supply Chain's `sc_inventory`, `sc_stock_movements`, `sc_purchase_orders`, `sc_goods_receipts`, `sc_stock_transfers`, `sc_stock_counts`. Two stock balances for the same product. This is the very thing the brief forbids | `V41`, `V86` |
| F-05 | S1 | **Card, EFT and account sales never reach the ledger.** A sale is attached to a cash session only when cash is involved (`isCashInvolved`), and the session-close journal sums only sales in that session. Non-cash sales have `cash_session_id` null, so they appear in no session, no Z-total and no journal | `:221-231`, `:159-161`, `:967-1010`, repository `sum*BySession` |
| F-06 | S1 | **Ledger posting is a single hard-coded batch.** One journal per session close, accounts fixed by code (`1010`, `4000`, `2100`), full total debited to cash whatever the tender, dated "today" not the trading day, no cost of sales or inventory, refunds and voids not netted. If an account code is missing it logs a warning and returns: **nothing is queued**, so sales are silently unposted. A void after close leaves the journal unchanged. The same COMPLETED-only filter drops a fully refunded sale from the journal if the refund happened before close, but a partial refund, or any refund after close, is never netted | `:52-54`, `:967-1010` |
| F-07 | S2 | **Transaction discount leaves VAT overstated and refunds over-return.** `transactionDiscountPct` reduces `totalAmount` but VAT is the sum of line VAT (the comment says it is reduced proportionally; the code does not). A full refund re-prices from the lines, so it returns more than the customer paid | `:303-324`, `:421-432` |
| F-08 | S2 | **Void restores full stock even after a partial refund** (double restock) and is allowed on a REFUNDED sale; it never checks whether the session is closed | `:509-546` |
| F-09 | S2 | **Cash refunds are not deducted from expected cash, except by accident.** `sumCashSalesBySession` counts only sales with status COMPLETED and no original id. A *fully* refunded sale turns REFUNDED (`markRefunded`), so it drops out of expected cash and the refund looks netted; a *partial* refund is never deducted, so the drawer shows a false shortage. A refund made after the session has closed changes nothing already recorded. A refund is attached to a session only if the method is CASH and a session is open; otherwise null. The same query counts a SPLIT sale's cash part as zero, because it tests `paymentMethod = 'CASH'`, so cash taken inside a split tender never raises expected cash | repository `:77-84`, `:410-414` |
| F-10 | S2 | **One open session per tenant, not per till or cashier.** `findOpenSession(tenantId)` returns the one open session; every cashier's cash sale lands in it. No unique partial index on open sessions, so two simultaneous opens can both succeed and then `findOpenSession` will fail | `:131-135`, `V55` (`idx_pos_sessions_open` is not unique) |
| F-11 | S2 | **No payment lifecycle.** CARD, EFT, ACCOUNT and VOUCHER are labels. The sale completes at once; `paymentRef` is free text. ACCOUNT creates no receivable and checks no credit limit; VOUCHER has no voucher engine | `ProcessSaleRequest`, `:249-268` |
| F-12 | S2 | **Refund and void authority is coarse.** Refund uses `POS_MANAGE`, void `POS_ADMIN`; the `POS_REFUND` permission exists and is unused. Reason is free text, no limits, no approval, no "own transaction" rule | `PosController.java:134-163`, `V55:91` |
| F-13 | S2 | **No audit trail beyond log lines.** No audit-trail facade call, no activity table; who changed a price, voided or refunded is only in the transaction row and the log | `PosService` imports (no `audittrail`) |
| F-14 | S3 | No locations, tills, devices or branch scope. Everything is one tenant-wide pool | schema |
| F-15 | S3 | No offline capability. The screen calls the API for every action; no queue, no local cache, no device id | `PosPage.tsx` |
| F-16 | S3 | No pricing engine: price is whatever the screen sends (F-01); no price lists, promotions, quantity breaks | n/a |
| F-17 | S3 | Receipt is a hand-built HTML string, not a numbered tax invoice. Number format `POS-000001`; refunds share the sequence with a `REF-` prefix. Whether it meets SARS tax-invoice content rules is **not verified** and must be confirmed by tax advice | `:549-608`, `:1210-1240` |
| F-18 | S3 | VAT is added on top of the unit price (`line = price − discount + VAT`). Whether catalogue prices are meant to be VAT-inclusive for retail was not established. **Open decision** | `PosTransactionItem.create` |
| F-19 | S3 | No loyalty, gift cards, returns reasons or disposition, exchanges, orders, hospitality, wholesale, promotions, reconciliation centre | n/a |
| F-20 | S3 | Front end is a single 1,858-line component with no tests; the catalogue is fetched whole for search | `PosPage.tsx` |
| F-21 | S3 | Test cover is one arithmetic class. Nothing for tenant isolation, stock, refunds, sessions or posting | `src/test/.../pos/` |
| F-22 | S3 | Receiving a purchase order updates cost price; the method used (last cost or average) was not read here | `receiveStock` (not reviewed) |

## 4. Not reviewed

`receiveStock` and `applyAdjustment` details, `notifyLowStock` and `evaluateCashVariance` internals, Z-report maths, the Fuel POS import (`fuel_pos_transactions`, `V717`: it records pump-system sales for comparison and "never posts stock or money", so Fuel does not use this module's engine today), the 200 lines of settings UI, the rest of the page's tabs, runtime behaviour, load, security configuration for the module.

## 5. Evidence still needed from you (cannot be read from code)

How real tenants use POS today (VAT-inclusive prices? card machines? number of cashiers?); whether any tenant has live stock in both `pos_stock_items` and `sc_inventory`; whether `Seams` skip settings are used for POS in production.

## Addendum (0659): finding found while fixing F-07

**F-23 (S2) — custom items could be refunded without limit.** `getAlreadyRefundedQty` matched refund lines to sale lines by catalogue item only. A refund line has its own id, and a custom (open) item has no catalogue item, so a custom line was never counted as refunded and could be refunded again and again. Two sale lines with the same catalogue item were also mixed together. Fixed in 0659 by recording the sale line on each refund line (`original_item_id`, V1321); older refund lines keep the old matching.

## Status after Phase 1A (patches 0654 to 0662)

| Finding | Status | How |
|---|---|---|
| F-01 price and discount trust | Fixed, opt-in | Input checks always on; price control per tenant (0656) |
| F-02 duplicate sale, numbering race | Fixed | Idempotency key from the screen, atomic counter (0657) |
| F-03 stock race | Fixed | Row version, 409 on conflict (0655) |
| F-04 two stock systems | **Open** | Decision OD-01, Phase 1B |
| F-05 non-cash sales outside sessions | Fixed, opt-in | Accurate cash-up (0658) |
| F-06 ledger posting | Partly fixed | Failures visible, post-again, tenant accounts, refund netting opt-in (0661). Cost of sales, post-close voids, clearing account, account sales still open |
| F-07 sale discount, refund amount | Fixed | 0659 |
| F-08 void rules | Fixed | 0659. Post-close void reversal open |
| F-09 expected cash | Fixed, opt-in | 0658 |
| F-10 one open session | Fixed | Unique index (0655) |
| F-11 payment lifecycle | **Open** | Phase 1B |
| F-12 refund authority | Fixed | POS_MANAGE or POS_REFUND, optional limit (0660) |
| F-13 audit trail | Fixed | 0660 |
| F-14 locations and tills | **Open** | Phase 1B |
| F-15 offline | **Open** | Phase 3 |
| F-16 pricing engine | **Open** | Phase 1B |
| F-17 receipt as tax invoice | **Open** | OD-13 |
| F-18 VAT inclusive pricing | **Open** | OD-02 |
| F-19 missing domains | **Open** | Later phases |
| F-20 front-end monolith | **Open** | Not started |
| F-21 test coverage | Improved | 7 tests to about 90, none run in the build workspace |
| F-22 cost method | **Open** | Not reviewed |
| F-23 custom item over-refund | Fixed | 0659 |

Everything marked "opt-in" is off until a tenant turns it on. Nothing in this table has been run against a real database or in the browser; that check is yours.
