# POS — integration map

## 1. Today

| Module | How POS uses it | Direction | Notes |
|---|---|---|---|
| Catalogue | `CatalogueFacade.findItemById` for name, SKU, VAT rate, default price | POS reads | Price is read for display (`StockItemResponse.sellingPrice`) but **not enforced on sale** (F-01) |
| Accounting | `AccountingFacade.postOnceOrRecord` at session close; account lookup by code | POS writes | One batched journal; hard-coded account codes (F-06) |
| Notifications | Low stock, cash variance, critical variance | POS writes | Edge-triggered for stock; tolerance-aware for variance |
| Shared | `VatRateProvider`, `TenantContext`, `billing.Seams` (skip accounting) | | `Seams` is outside the module's declared dependencies |
| Supply Chain | **None** | | Duplicate stock and purchasing (F-04) |
| Invoicing | None | | ACCOUNT sales create no invoice |
| CRM | Free `customerId`, `customerName` on the sale | | No lookup, history or credit |
| Fuel | None; Fuel records pump-system sales separately (`fuel_pos_transactions`, V717) | | |
| Approvals | None | | Engine available |
| Audit trail | None | | Facade available |
| Documents / Evidence | None | | Receipt not stored as a document |
| HR | None | | Staff name copied as text |

## 2. Target ownership

| Function | System of record | POS role |
|---|---|---|
| Products, barcodes, VAT category | Catalogue | Reads; caches for offline |
| Stock balance and movements | Supply Chain inventory (decision OD-01) | Calls reserve / issue / return by sale id |
| Selling price rules | New pricing engine | Asks for the price; stores a snapshot |
| Tax | Shared tax service | Asks; stores amounts |
| Sale and its state | POS | Owns |
| Payments | New payment capability | Creates payment rows; provider state is the provider's |
| Customer | CRM | Links |
| Tax invoice, credit note, account sale | Invoicing | Calls for account sales and invoices; till slip is POS |
| Journal | Accounting | Sends events keyed by sale id |
| Permissions | IAM | Consumes |
| Approvals | Approvals | Submits and reads decisions |
| Audit | Audit trail | Writes |
| Pumps, tanks | Fuel | POS never touches |

## 3. Event table (target)

| Trigger | Event | Consumer | Idempotency key |
|---|---|---|---|
| Sale completed | `pos.sale.completed` | Stock facade: issue | `(tenant, sale_id, line_id)` |
| Sale completed | same | Accounting: revenue, VAT, clearing, cost of sales | `(tenant, 'pos-sale', sale_id)` |
| Sale completed on account | same | Invoicing: invoice | `(tenant, 'pos-sale-invoice', sale_id)` |
| Refund completed | `pos.refund.completed` | Stock (return with disposition), Accounting (reversal), Invoicing (credit note) | `(tenant, refund_id)` |
| Void | `pos.sale.voided` | Stock, Accounting | `(tenant, sale_id, 'void')` |
| Shift closed | `pos.shift.closed` | Accounting (cash over/short), Notifications | `(tenant, shift_id)` |
| Low stock, variance, payment failure | notification | Notifications, Tasks | by event |

All delivery through a transactional outbox with retry and a visible failed list. The existing Accounting failure queue (`Posting problems` screen) can be the destination for ledger failures.

## 4. Fuel station with shop

| Item | Owner |
|---|---|
| Diesel dispensed | Fuel |
| Coffee, sandwich, water | POS |
| One payment covering both | Payment capability allocates to two documents; one payment row per tender |
| Statement | Accounting ledger lines from each owner |

Rule: a till-paid fuel tab counts as revenue once, in the owner that recognises it (existing decision to preserve).

## 5. Dependency changes needed

| Change | Why |
|---|---|
| Declare `billing` or remove `Seams` use | Module rules |
| Add `supplychain` (facade), `approvals`, `audittrail`, `crm` to allowed dependencies | New integrations |
| Supply Chain stock facade | Today only `SupplierFacade` exists |
| Shared payment and tax capabilities | Do not exist as modules |
