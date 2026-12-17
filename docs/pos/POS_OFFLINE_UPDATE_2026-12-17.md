# POS offline: update to match decision OD-15

Status: design only. No code changed. Written 2026-12-17.
This updates `POS_OFFLINE_RESILIENCE_PLAN.md` (which stays as the longer background) to match the owner's decision. Nothing here is a tax or legal opinion; the till slip numbering offline needs the same practitioner approval as OD-13.

## 1. What the owner decided (2026-12-17)

**First release is cash only offline.** It uses last-synced prices, a configurable offline allowance, unique local transaction IDs, queued sales and stock movements, duplicate-proof upload, a stale-stock flag, and reconciliation of discrepancies.
**Not allowed offline:** account sales, card payments recorded as authorised, gift-card redemption, loyalty redemption, credit overrides, and price or tax changes.
Offline sales **may earn loyalty points once synced**. Offline sales are **pending inventory movements**, not authoritative deductions.

## 2. What exists today (checked against the code)

| Question | Today |
|---|---|
| Does the app open offline? | The service worker keeps the app shell, so the page can open. It deliberately never serves server data from a cache (`public/sw.js`). |
| Is there a product, price or tax cache? | **No.** The till searches the server for every item. |
| Is there an offline queue? | **Not in POS.** Fuel's driver phone has one (`fuel/offlineQueue.ts`): items kept on the device with their own id, sent in order, a network failure stops the run, a server refusal marks one item failed for retry or discard. It is the pattern to copy. |
| Duplicate protection for a sale | The till sends an `Idempotency-Key` header and the platform filter replays a repeated request on the same path. The sale itself carries **no client key and no unique index**. I did not confirm how long the filter remembers a key, and an offline sale may arrive days later, so the sale should be duplicate-proof in the database itself. |
| Sale numbers | The server numbers a sale `POS-000123` when it saves it. An offline till cannot get that number at the time of sale. |
| Original sale time | The sale's `created_at` is when the server saved it. There is no separate "sold at" time. |
| Closing a shift | Needs the server. A shift cannot be closed offline. |
| Stock when selling | With Supply Chain stock, a sale issues stock through `StockFacade` and refuses when stock is short unless negative stock is allowed. |

## 3. Findings

1. **A durable key on the sale is the foundation.** Without a unique client transaction id on the sale row, a late or repeated upload could create a second sale. This can be built first, with no offline feature, and is useful even online (a timed-out sale that is retried).
2. **Two times are needed:** when the sale happened (device time, kept as given) and when the server received it, as with the sale date and posting date in OD-16. A large difference between the device clock and the server is flagged, not hidden.
3. **Slip numbering offline needs a decision.** Options: (a) each device gets a reserved block of numbers and prints them as the till slip number; (b) the slip shows the local transaction id and the server's `POS-` number is given at sync. The owner asked for a numbered slip on every sale, so (a) is the closer fit (Q21).
4. **The shift can outlive the connection but not be closed without it.** So a sensible rule is: the shift cannot be closed from a till that still holds queued sales. If a manager closes the shift elsewhere first, the late sales cannot go into the closed totals silently; they go to an exception list (section 6).
5. **No customer or card data offline.** The customer search needs CRM, and account and card tenders are not allowed offline, so the offline cart holds items, prices as of the last sync, and cash only.
6. **Price and tax changes are not allowed offline.** That means no manual price, no custom (cashier-priced) item, and, unless the owner says otherwise, no discounts (Q23). The tax rate on each line is the one in the last snapshot, so this ties to the tax model work (T1, T2).
7. **The "encrypted queue" in the older plan should not be promised.** A browser has no safe place to keep an encryption key, so encrypting the queue gives little real protection. What protects the data is keeping little in it: no card data, no customer details, only items, prices and cash amounts.
8. **Stock is a pending movement.** On upload the sale is accepted (it happened), the stock issue is recorded, and if stock was short or the item changed, a **stock exception** is raised for the person who controls stock. The till shows each item's stock as of the last sync, marked stale with its time.
9. **Local storage is small.** The Fuel queue uses browser local storage. A day of cash sales fits, but a large queue should use IndexedDB. Start with local storage plus a visible size and a hard stop at the allowance.

## 4. Design

### 4.1 Settings (all off by default)

`offlineSelling` (off). `offlineAllowance`: the most a single till may sell offline before it must reconnect, as a total value and a count of sales; **no number is chosen here, and selling offline stays off until the owner sets one** (Q22).

### 4.2 Devices

A till registers a device id (a random id kept in the browser, tied to the till and user, shown to a manager, revocable). A revoked device's uploads are rejected into quarantine. Records: id, name, till, registered by and at, last sync, revoked.

### 4.3 Snapshot (last-synced prices)

`GET /pos/offline/snapshot`: sellable items with name, SKU, barcode, selling price, tax rate and class **as the server would apply them**, stock on hand as at that moment, and a version stamp and time. Only active, sellable items; capped in size; the till refuses to start an offline sale when the snapshot is older than a limit the owner sets (Q24).

### 4.4 Offline sale

On the device: a cash sale of snapshot items at snapshot prices, with a local transaction id (UUID), a device id, a slip number from the device's reserved block, the device time, items, quantities, prices and tax as sold, cash tendered and change. The till prints the slip first, queues second, and never loses the sale if printing fails. Tenders other than cash are not offered offline. The server also refuses them if sent.

### 4.5 Upload and conflicts

`POST /pos/offline/sync`, a batch where each sale is judged on its own:

| Result | Meaning |
|---|---|
| `ACCEPTED` | Saved as a normal cash sale in the shift, with the device time as the sold time. |
| `DUPLICATE` | Same local transaction id seen before; the original result is returned and nothing is saved. |
| `EXCEPTION` | Saved, but held for review: shift already closed, stock short, price differs from the current price beyond the owner's tolerance, device clock far from server time, item no longer sellable. It never enters closed shift totals silently. |
| `REJECTED` | Not saved: revoked or unknown device, a tender that is not cash, a missing or malformed field. Kept in a quarantine list; the batch is not lost. |

Every result is recorded in an **offline log** (sale id, device, result, reason, times) and exceptions appear on a manager's list with the reason and what was done. A late-sync sale that a manager accepts is posted to the shift journal on the day it is accepted, and the original sale time is kept (the OD-16 rule).

### 4.6 Stock and loyalty

The stock issue for an accepted offline sale goes through the same stock path as an online sale, forced to allow a shortage for this case and recorded as an exception when short. A shortage is never turned into a refusal of a sale that already happened. Loyalty points for an offline sale are earned when it is accepted, once, by the sale's key (needs the loyalty engine, L2).

### 4.7 Screen

A visible banner while offline with the queue count, the oldest item's age and the allowance used; a Sync now button; a list of queued sales with Retry or Discard for a refused one (a discard asks for a reason and is logged); the shift's Close button disabled until the queue is empty.

## 5. Slices (each independently testable; off by default)

- **O1:** `client_transaction_id` on the sale with a unique index per tenant; the sell route accepts it and returns the original sale on a repeat; the till sends one with every sale. Useful online and behaviour-preserving without the key.
- **O2:** settings, devices (register, revoke) and the offline log table.
- **O3:** snapshot endpoint with version and size cap.
- **O4:** the sync endpoint, the result rules as a pure class with tests, and the exception list route.
- **O5:** the device queue (copying Fuel's), banner, cash-only till mode, snapshot refresh, and the close-shift block.
- **O6:** manager screens: devices, offline log, exceptions.
- **O7:** stock exceptions and the stale-stock flag on the till.
- **O8:** loyalty earn on sync (after the loyalty engine).

## 6. Tests to write

Connection dropped after the request left and before the reply; the same local id sent twice and in two batches; a batch with one bad sale and one good one; sync after the shift is closed; revoked device; clock far from server time; stock short on sync; a non-cash tender in an offline upload; allowance reached; a queue that survives a page reload and a browser restart; printing failure not losing the sale.

## 7. Questions

- **Q21:** offline slip numbering: a reserved block per device printed as the slip number (default), or the local id on the slip and the `POS-` number given at sync?
- **Q22:** the offline allowance values (per sale, per till total, count). No default; offline stays off until set.
- **Q23:** are percentage discounts allowed offline? Default: no.
- **Q24:** how old may the snapshot be before offline selling stops? Default: none set; offline selling needs a value.
- **Q25:** may the shift be closed from another device while a till still holds queued sales? Default: yes, with the late sales going to the exception list.

## 8. Not verified

Read from the code only; nothing was run. I did not confirm how long the platform's idempotency filter keeps a key, whether `StockFacade` can be told to allow a shortage for one issue, or how much local storage the target tills allow.

## 9. Built so far

- **O1 (built in 0766):** `client_transaction_id` on the sale, unique per business, accepted by the sell route; a repeat returns the first sale and makes nothing new; the till sends one with every sale. Everything else (O2 to O8) is not built. Q21 to Q25 are unanswered, and O2 onward needs them (O2 and O3 need only Q22 and Q24; O5 needs Q21 and Q23).
- **O2 (built in 0773, never run):** `V1358` creates `pos_offline_settings` (off when no row; switching on needs all four limits; no defaults), `pos_offline_devices` (unique till id and unique code per business, so two tills cannot share a slip prefix) and `pos_offline_log` (empty until O4). Routes `/pos/offline/settings` and `/pos/offline/devices` (register, revoke with a reason), audited. Nothing reads them yet, so sales behave exactly as before. O3, O4 and O7 follow.
- **O3 (built in 0774, never run):** `GET /pos/offline/snapshot` (POS_SELL), read only, refused unless offline selling is on and ready. Prices, VAT rate and tax class come from the same lookups the till's pricing uses (two small public methods added to `PosService`). The version stamp ignores stock, so a sale does not force a new download. Capped at 5000 items; over that it refuses instead of sending part of a list. Nothing else uses it yet (the desktop app still builds its own list from `/pos/stock` and the catalogue).
- **O4 (built in 0775, never run):** `POST /pos/offline/sync`, `GET /pos/offline/exceptions`, `POST /pos/offline/exceptions/{id}/dismiss`. The result rules are a pure class (`PosOfflineSyncRules`) with tests. **Differences from section 4.5, on purpose:** (1) an `EXCEPTION` sale is **not saved as a sale**; it is kept in the log with its items, prices and cash, because saving a sale into a closed shift or with short stock would change closed totals or stock. A manager decides. (2) There is **no step yet that posts a held exception as a sale**: the dismiss route only records that a manager dealt with it. Posting is a later, separate step. (3) A short-stock sale is held, not forced through (that is O7). (4) The saved sale carries its arrival time; the till's sale time is only in the log. (5) The clock check can only catch a till clock that is *ahead*; a long offline spell is normal and is not flagged. The desktop app does not call the sync route yet.
- **O7 (built in 0776, never run):** a sale that already happened is no longer held because stock is short. The sale goes through the ordinary route with a new, additive stock-check variant (`PosStockPort.checkSale(..., shortages)`; null keeps the old refusal exactly), stock goes below zero on both stock set-ups, and `pos_offline_log.stock_note` (`V1360`) leaves a note on the exceptions list for the person who controls stock. This follows the owner's OD-15 wording that an offline sale is a pending inventory movement and that a shortage is never turned into a refusal of a sale that already happened. **Replaces point (3) of the O4 note above.** The *stale-stock flag* (showing stock as of the last download, marked stale with its time) is a till screen feature and is not built: the price list already carries its own `generatedAt` and per-item stock for the till to show.
- **Desktop client (built in 0777, never run against a real server):** server limits and price snapshot used, held sales sent through `/sync`, results shown on the Unsent sales screen, stale-stock hint on tiles and cart lines, register/check buttons in Settings. **O5 and the stale-stock flag are now built on the till.** Manager screens: see 0778.
- **O6 manager screens (built in 0778, desktop app, never run against a real server):** limits, register of tills, and the held-sales and stock-short list with a recorded decision. Posting a held sale was added in 0779 (O9).
- **O9 posting a held sale (built in 0779, never run):** a manager can post a held sale as the till made it, with a note. See the contract. This closes the gap that held sales could only be keyed in again by hand. It adds no new permission: it needs POS_MANAGE, as dismissing does. If you want posting to need POS_ADMIN instead, say so.
- **Shift id on offline sales (0780):** the till sends the shift it last knew to be open. **O8 is parked, not built:** with cash-only, no-customer offline sales there is no loyalty member to earn points; it needs your decision to allow a customer offline, and Q17 and Q4 first.
