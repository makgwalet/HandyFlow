# POS — stock through Supply Chain: design (Phase 1B-1)

Status: 1B-1a (port) and 1B-1b (facade) are built; nothing is switched. OD-01, OD-08, S-1 and S-6 were answered on 2026-12-16 (see `POS_OPEN_DECISIONS.md`). Details that changed while building: the facade is `StockFacade` with `storeLocation`, `availability`, `issueForSale` and `returnToStock` (refund and void share one method, with a reference kind); there is no separate `reverseSale` or `adjust` yet, because POS passes the unrefunded quantity itself; the unique index is on POS reference types only. Everything below is written so that a tenant keeps today's behaviour until a per-tenant switch is flipped.

## 1. What the code shows

| Fact | Evidence |
|---|---|
| POS keeps its own stock: `pos_stock_items` (one row per catalogue item per tenant), `pos_stock_movements`, adjustments, purchase orders | V41, V55 |
| Supply Chain keeps stock **per location**: `sc_inventory` (unique per tenant, location, item), immutable `sc_stock_movements`, weighted-average cost, reserved and in-transit quantities | V86, `ScInventory` |
| The Supply Chain schema already expects POS: movement types `SALE` ("consumed by POS sale") and `RETURN_IN` ("returned from customer") exist; the migration comment says POS stock is "for retail terminal use" | V86 lines 109 to 112 and 160 to 175 |
| Supply Chain writers today: goods receiving, quarantine, supplier returns, `ScmService` opening stock. Each takes a **pessimistic row lock** (`lockByTenantIdAndLocationIdAndCatalogueItemId`) before changing a quantity | `ScInventoryRepository`, `GoodsReceivingService:170`, `QuarantineService:53` |
| Supply Chain warns, does not refuse, when stock goes negative ("strict enforcement can be enabled via a tenant configuration flag") | `ScInventory.adjustQty` |
| Supply Chain exposes **no stock facade**, only `SupplierFacade` | `supplychain/application` |
| Warehousing (V258) is a 3PL for other businesses' goods and deliberately does not touch `sc_*`. It is **not** a third own-stock system | V258 header |
| POS items have a `track_stock` flag (services are not tracked); `sc_inventory` has none | `PosStockItem`, `PosService:278` |
| POS stock row now has an optimistic lock (0655); Supply Chain uses pessimistic locks. Two ways of locking, same goal | |

## 2. Target shape (option B from the architecture document)

Supply Chain inventory is the only quantity. POS asks for it through a new facade and records the sale-to-movement link by reference.

```
POS sale ──► PosStockPort ──┬─► LegacyPosStock   (today's pos_stock_* tables)       tenant switch = POS
                            └─► SupplyChainStock ──► StockFacade ──► sc_inventory   tenant switch = SUPPLYCHAIN
```

`PosStockPort` is a small interface inside POS. All stock reads and writes in `PosService` go through it. The first patch only introduces the port and the legacy implementation (no behaviour change, existing tests keep passing), so the switch is a configuration choice and not a rewrite.

## 3. `StockFacade` (new, in `supplychain.application`)

| Method | Purpose |
|---|---|
| `availability(tenant, location, itemIds)` | On hand, reserved, available, average cost per item. Read only |
| `issueForSale(tenant, location, saleRef, lines, allowNegative)` | Takes stock out for a sale. Locks each row, refuses if short unless `allowNegative`, writes a `SALE` movement per line, returns the unit cost used (for cost of sales later) |
| `returnFromSale(tenant, location, refundRef, lines, disposition)` | Puts stock back as `RETURN_IN` (resellable) or `WASTE` (damaged). Costs at the original sale cost |
| `reverseSale(tenant, location, saleRef)` | For a void: puts back what was issued and not already returned |
| `adjust(tenant, location, ref, lines, reason)` | Counts and write-offs, replacing POS adjustments for switched tenants |
| `defaultStoreLocation(tenant)` | The tenant's default `STORE` or default location; created ("Main store") on first use if none |

Rules that make it safe:
- **Idempotent by reference.** A new unique partial index on `sc_stock_movements (tenant_id, reference_type, reference_id, inventory_id, movement_type)` for `SALE` and `RETURN_IN` means replaying a sale never takes stock twice. The unique index is the guarantee; a pre-check is only a courtesy. (This also protects the retry path added in 0657.)
- **Lock order.** Lock lines in item-id order, so two sales with the same items cannot deadlock.
- **Negative stock is a parameter**, not a global: POS passes the tenant's choice (decision OD-08, default refuse).
- **Non-stock items.** Catalogue items of a service type, or flagged not tracked, are skipped by the facade. The tracked flag must come from the catalogue or the facade needs one (open item, section 6).
- Cost comes from the inventory row's weighted average; POS stops keeping its own `cost_price`.

## 4. Per-tenant switch and cut-over

New setting `stock_source` on `pos_settings`: `POS` (default, today) or `SUPPLYCHAIN`. Nothing changes for any tenant until it is flipped.

Cut-over for one tenant, in order:
1. **Pre-check report** (read only): POS items with no matching Supply Chain row, items with stock on both sides and different quantities, open POS adjustments and purchase orders, negative POS balances, items with no catalogue entry. Must be reviewed by the owner.
2. **Settle open documents:** apply or cancel open POS adjustments; receive or cancel open POS purchase orders. The switch is refused while any are open.
3. **Quiet window:** no open cash session (the switch refuses otherwise).
4. **Copy balances:** for each POS item, an `OPENING` movement into the default store location with reference `POS_MIGRATION`, quantity = POS on hand, unit cost = POS cost price, reorder level and quantity copied. Idempotent: re-running adds nothing. Where Supply Chain already holds stock for the item in that location the **difference** is reported, never silently added.
5. **Reconciliation report:** POS total versus Supply Chain total, by item. Zero difference required to proceed.
6. **Flip the switch** (audited: `POS_STOCK_SOURCE_CHANGED`).
7. POS stock tables stay, read only, for a retention period; stock screens in POS read the facade.

Rollback: possible only before the first sale after the flip (flip back, nothing to undo). After sales have happened on Supply Chain, rolling back means copying balances back; build that as a reverse of step 4 if wanted, and decide the retention period (open decision).

## 5. What happens to POS stock features once switched

| POS feature | When `stock_source = SUPPLYCHAIN` |
|---|---|
| Stock list, low stock, barcode lookup, movements | Read through the facade |
| Create or edit stock item | Reorder levels edited in Supply Chain; POS keeps a link only |
| Adjustments and purchase orders in POS | Refused with a message pointing to Supply Chain (goods receipts, stock counts). Not deleted |
| Sale, refund, void | Through the port: `issueForSale`, `returnFromSale`, `reverseSale` |
| Low-stock notifications | From Supply Chain's existing weekly digest and POS's immediate edge trigger, de-duplicated by item |

## 6. Open points that need an answer or a look before code

| # | Question | Why it matters |
|---|---|---|
| S-1 | Which location does a till sell from? One default store per tenant now; one per branch later (decision with locations, F-14) | Sets the facade's location argument |
| S-2 | How is "not a stock item" known? Catalogue item type, a flag on `sc_inventory`, or a catalogue field | Services must not hit stock |
| S-3 | Supply Chain `ScmService` reservation fields (`qty_reserved`) are for open POs; POS holds (parked sales) are a later feature | Avoid mixing meanings |
| S-4 | Cost method: weighted average (Supply Chain) replaces POS cost price. Receiving cost method in POS was not reviewed (F-22) | Cost of sales, margin reports |
| S-5 | Existing tenants that already use **both** modules and may have the same items in both systems with different quantities | The pre-check report exists for this; the answer per tenant is human |
| S-6 | Retention and rollback period for POS stock tables | Section 4 |
| S-7 | Should Supply Chain be usable by a shop that does no procurement (hide purchasing menus)? Entitlement and navigation question | Module catalogue, not code |

## 7. Patch plan (each independently testable)

| Patch | Content | Behaviour change |
|---|---|---|
| 1B-1a | `PosStockPort` + `LegacyPosStock`; `PosService` calls the port; characterisation tests unchanged | None |
| 1B-1b | `StockFacade` in Supply Chain, unique partial index, tests (idempotency, locking order, negative stock, non-stock items) | None (nothing calls it) |
| 1B-1c | `SupplyChainStock` implementation of the port; `stock_source` setting (default POS); module dependency `pos` to `supplychain::*` | None while setting is POS |
| 1B-1d | Pre-check, copy and reconciliation tools; switch endpoint with its refusals; audit | Only for a tenant that runs the cut-over |
| 1B-1e | Screens: stock source in settings, read through port, refusal messages for retired POS documents | Only after switch |

## 8. Tests that must exist before any tenant is switched

Two concurrent sales of the last unit (one wins); the same sale key twice (one movement); a refund then a void (stock back once); a service item sold (no movement); negative stock refused and allowed per setting; cut-over run twice (no double opening); cross-tenant ids (not found); reconciliation difference blocks the switch.

## 9. Decisions I need

1. **OD-01:** go with Supply Chain as the only stock balance? (My recommendation: yes.)
2. **OD-08:** default for selling below zero. (My recommendation: refuse, per-tenant override.)
3. **S-1:** one default store location per tenant for now?
4. **S-6:** keep POS stock tables read only for how long after a switch? (Suggestion: until you say; never drop them in this phase.)

Not assumed: any tenant's data, any price, and which tenants should be switched or when.
