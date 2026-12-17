# POS — offline and resilience plan

> **Updated 2026-12-17:** the owner's decision OD-15 (cash only offline in the first release) is worked through in `POS_OFFLINE_UPDATE_2026-12-17.md`, which takes precedence where the two differ. In particular it drops the promise of an encrypted queue and starts with a durable key on the sale.

## 1. Today

Nothing is offline. The screen requires the API for products, sale, session and receipt. A dropped connection during `POST /pos/sell` leaves the cashier not knowing whether the sale was saved, and with no idempotency (F-02) a retry may duplicate it. Power loss mid-sale loses the cart (client-side only). Stock and sale commit in one database transaction, so a server-side crash does not leave a half-saved sale (to be confirmed by a test).

## 2. Principle

Offline is designed in, cash first, per-tender policy, never simulating approval.

## 3. Phased plan

| Step | What | Depends on |
|---|---|---|
| R1 | **Safe retry**: client key per sale submission; replay returns the original result | Phase 1A |
| R2 | Cart persisted locally so a refresh or power cut does not lose it | Front end |
| R3 | Device registration and a device id on every sale | Phase 1B |
| R4 | Local product, price and tax cache with version and expiry | Catalogue read API with version stamp |
| R5 | Local encrypted queue of **cash** sales with original time, device, receipt number from a device-reserved block | R1, R3, R4 |
| R6 | Sync endpoint: batch with per-sale keys; server returns per-sale result (accepted, duplicate, conflict) | R1 |
| R7 | Conflict log: stock short, price changed, closed shift, revoked device | R6 |
| R8 | Sync dashboard and alerts (queue size, oldest item, devices offline) | R6 |
| R9 | Optional: other tenders only where the provider supports offline | Provider |

## 4. Tender policy (default)

| Tender | Offline |
|---|---|
| Cash | Allowed within a per-device limit |
| Card | Only if the provider's device authorises offline; otherwise blocked. Never mark approved without provider confirmation |
| EFT, QR | Blocked offline (cannot confirm) |
| Account | Blocked, or limited to a stored per-customer offline limit |
| Refund | Blocked offline |
| Voucher, loyalty | Blocked (balance unknown) |
| Price override | Blocked unless an offline limit is configured |

## 5. Receipt numbering offline

Each device receives a reserved block of numbers (for example 100) per day; gaps are explained in a "number gap" report, never reused. Documents that need strict sequence (tax invoices) are not issued offline; a till slip is, and the invoice number is assigned at sync if the business needs one. Confirm numbering rules with tax advice.

## 6. Conflict rules

| Conflict | Action |
|---|---|
| Duplicate batch or sale key | Ignore, return original |
| Stock insufficient on sync | Accept the sale (it happened), create a stock exception for the controller |
| Price differs from cache | Accept at the sold price, flag if outside tolerance |
| Shift already closed | Accept into a late-sync exception, supervisor review, never into the closed totals silently |
| Revoked device | Reject, quarantine the batch, alert |
| Device clock far from server time | Flag and record both times |

## 7. Load-shedding

UPS guidance for terminals and routers; printer failure must not lose the sale (sale first, print after, reprint logged); recovery on restart reloads the queue and open cart; a visible "offline" banner with queue count.

## 8. Tests

Kill the connection after request sent and before response; replay same key; submit the same batch twice; sync after shift close; revoked device; clock skew; power cut simulated by process kill with queue on disk.
