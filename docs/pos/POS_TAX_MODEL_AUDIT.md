# POS tax model: audit and design (decision OD-02)

Status: audit and design only. No code changed. Written 2026-12-17.
Nothing here is a tax or legal opinion. The owner's rule stands: a South African tax practitioner approves the VAT treatment, receipt wording and numbering before production use.

## 1. What the owner decided (2026-12-17)

- Retail prices are VAT-inclusive by default, configurable per tenant.
- Configuration must tell apart: VAT-registered or not; inclusive or exclusive display; rate and category per product; effective dates; exempt, zero-rated and standard items.
- B2B may use VAT-exclusive price lists.
- Price and tax components are stored separately; promotions, discounts and quantity breaks keep the tax breakdown.
- Never assume every product is standard-rated.

## 2. What exists today

| Where | What it does | File |
|---|---|---|
| Catalogue item | Stores `vat_rate` (percent) and `vat_exempt`. | `CatalogueItem` |
| Catalogue tax class | Reads a class from those two columns: STANDARD (non-zero rate), ZERO_RATED (0%), EXEMPT (exempt flag). Only the standard rate or 0% is accepted on save. No category-level rate, no per-item effective date. | `TaxClassRules` |
| Company VAT setting (Invoicing) | Per company: registered or not, standard rate, effective date, with history. A company with no setting is treated as registered at the platform rate. A company that is not registered charges 0% whatever the item says. | `VatSettingService`, `VatRules` |
| Invoicing documents | Decide a line's rate from the company setting on the day plus the item's class, never from the request. | `DocumentVatPolicy`, `DocumentRules.lineRate` |
| Public lookup | `InvoicingFacade.vatTreatment(tenant, day)` gives registered, rate, configured, effective date. Earthmoving already uses it. | `InvoicingFacade` |
| POS server | `resolveVatRate`: the catalogue item's own `vatRate`, else the platform 15%. A custom item (no catalogue link) always gets the platform 15%. | `PosService.resolveVatRate` |
| POS line math | **Exclusive**: `net = price x qty - line discount`; `VAT = net x rate`; `line total = net + VAT`. The till adds VAT on top of the price. | `PosTransactionItem.create` |
| POS till screen | Repeats the same math in the browser. Falls back to a hard-coded 15% and shows the label "VAT (15%)". | `PosPage.tsx` |
| POS refunds | Reuse the original line's rate and price, so a rate change after the sale does not alter the refund. | `processRefund` |
| POS ledger journal | Uses the stored VAT totals per shift. | `attemptSessionJournal` |

## 3. Findings

1. **POS ignores the company's VAT setting.** A business that is not VAT-registered would still have VAT added at the till, and a rate change in Invoicing does not reach POS. Invoicing, Earthmoving and others already follow the setting; POS is the outlier.
2. **POS stores the rate on each catalogue item.** A standard-class item holds a number that may be older than the company's current rate. Invoicing treats that number as only a hint for this reason.
3. **POS prices are exclusive; the decision is inclusive retail.** The current model cannot take a shelf price of R115 and split it. The stored columns (`unit_price`, `vat_rate`, `vat_amount`, `line_total`) already keep price and tax apart, so storage does not need to change, only how the line is worked out.
4. **A custom item has no tax class.** At present it is always standard. "Never assume every product is standard-rated" means the till needs a way to choose standard, zero-rated or exempt for it.
5. **The till and the server each do the sums.** Any new rule would have to be written twice and could drift. The server should return the priced cart and the till should display it.
6. **Receipt and Z-report wording** shows "incl. VAT" and a fixed rate in places; these follow whatever is decided here.
7. **Unaffected:** refunds (they copy the original line), the shift journal (it reads stored VAT), exchanges (they reuse the sale path).
8. **Gap against the owner's list:** item-level effective dates do not exist in Catalogue. Company-level effective dates do. See question Q6.

## 4. Proposed slices (each independently testable; all off by default)

**T1: follow the company VAT setting (server).**
New per-tenant setting `useCompanyVat`, default off, so nothing changes until a business switches it on. On: the rate for a line is worked out by a pure rule from the company's treatment on today's business day and the item's class:
- not registered: 0% on every line;
- registered, EXEMPT or ZERO_RATED item: 0%;
- registered, STANDARD item: the company's standard rate on the day;
- custom item: the class chosen at the till (default standard).
POS gains a dependency on `invoicing` (Modulith allowed dependencies; Earthmoving already has it) and the Catalogue summary needs to carry the class (or `vatExempt` plus rate, which it already carries). The stored line keeps the rate it was sold at.

**T2: inclusive price entry (server).**
New per-tenant setting `pricesIncludeVat`, default off for every existing tenant (see Q2). On: a line's entered price is the VAT-inclusive shelf price. The line works out `gross = price x qty - discount`, then `net = gross / (1 + rate)` and `VAT = gross - net`, rounded per line to cents, so the customer pays exactly the shelf price. Stored: `unit_price` as the ex-VAT unit price, `vat_rate`, `vat_amount`, `line_total`; the entered gross is kept alongside so the receipt can show it. Discounts apply to the gross, so a 10% discount leaves a correct breakdown. Refunds reuse stored lines and are unchanged.

**T3: server prices the cart.**
A read-only `POST /pos/price-cart` returns each line's net, VAT, total and the basket totals using the same rules as the sale. The till shows those numbers and stops doing its own VAT sums, and the hard-coded "VAT (15%)" label becomes the real rate or "VAT".

**T4: custom-item class at the till.**
A small selector on a custom line: standard, zero-rated, exempt. No class is guessed.

**T5: B2B price lists (Catalogue).**
A price list carries its basis (inclusive or exclusive). This is a Catalogue change; POS only reads the basis. Not started until the owner confirms B2B through POS is wanted.

**T6: reporting.**
Z-report and sales reports split takings into standard, zero-rated and exempt, each with net and VAT. Needs the class stored on each line (a nullable column, empty on old rows, shown as "not recorded").

## 5. What stays out of POS

POS does not own the VAT setting, the tax classes or the price lists. It reads them. POS does not file or calculate VAT returns.

## 6. Questions

- **Q2 (already open):** VAT-inclusive for new tenants only, with existing tenants unchanged until they switch? Default: yes. Note: how a "new tenant" gets the setting turned on is an onboarding step that is not part of POS.
- **Q5:** A business that is not VAT-registered: should POS show no VAT line at all, and hide "tax invoice" wording? Default: no VAT line, no wording; the tax practitioner reviews.
- **Q6:** Item-level effective dates (an item changes class on a date)? Default: not built. Standard items follow the company's dated rate automatically; a change of class is done in the Catalogue on the day.
- **Q7:** Custom items at the till: allow all three classes, or standard only for cashiers and the other two for managers? Default: all three, because the cashier knows what is being sold.

## 7. Order

T1 first (it fixes the not-registered case and is off by default), then T2, then T3 (so the till and server cannot disagree), then T4, T6. T5 waits for the owner.

## 8. Not verified

Nothing was run for this document; it is read from the code. In particular I did not confirm how a tenant's VAT setting is created at sign-up, or that the invoicing dependency passes the Modulith architecture test.

## Build status

T1 built (0722), off by default. The till preview still uses a fixed 15% until T3.
T3 built (0723): `POST /pos/price-cart`, totals rule shared with the sale, the till shows the server's numbers.

## T2 groundwork (0724) and why the setting is not built yet

The arithmetic for VAT-inclusive prices is built and tested (`PosInclusiveRules`), but **nothing uses it yet and there is no setting**. Reading the code for the wiring showed that a VAT-inclusive sale cannot be added safely as one small step:

1. **A stored unit price cannot be turned back into the shelf price.** `unit_price` has two decimals. A shelf price of R10.00 at 15% has an ex-VAT unit price of 8.70 (rounded); recomputing exclusively from it gives VAT 1.31 and a total of R10.01. So a refund that rebuilds the line from the stored unit price (`processRefund`, near the line that calls `PosTransactionItem.create` with `orig.getUnitPrice()`) would be a cent out. The rule `PosInclusiveRules.refund` takes a refund from the **stored** gross and VAT of the sold line instead, so returning the whole line returns exactly what was charged.
2. **Several places assume net.** Sale totals (`subtotal` is a sum of unit price times quantity; the sale discount is shared over net values), the refund rules that share a sale discount, the exchange quote, the receipt line "qty x unit price", the till's "Subtotal (excl. VAT)", the margin report and the Z-report breakdown.
3. **Proposed representation for T2b:** a nullable-safe column `price_includes_vat` on the sold line (false on every existing row), with `unit_price` holding the shelf price the cashier saw, `discount_amount` taken off the gross, `vat_amount` and `line_total` from `PosInclusiveRules.line`. Every reader that matters branches on that column: refunds and exchange use stored amounts, the sale discount uses `priceWithSaleDiscount`, the receipt and till subtotal are shown as net by subtracting VAT. Mixed carts (old lines are never inclusive, so only new sales) need no migration of history.
4. **Order for T2b:** sale and price-cart, then refund and exchange, then receipt, reports and Z-report, then the setting `pricesIncludeVat` (off by default; Q2 default: new tenants only). Each is testable alone, and the setting stays absent until the refund path is done.

Nothing in this patch changes a sale, a refund or a setting.
T2 complete as a setting (0728), off by default; needs a real-system trial before use.
T4 (0729) and T6 (0730) built. T5 (B2B price lists) still waits for the owner.
