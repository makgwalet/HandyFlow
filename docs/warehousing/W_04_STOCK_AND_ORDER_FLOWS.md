# Warehousing: stock and order flows

## 1. Inbound
1. **Shipment (ASN):** a client (or staff for them) creates a shipment with lines. Status `EXPECTED → PARTIALLY_RECEIVED → RECEIVED`, or `CANCELLED`.
2. **Dock appointment (optional):** a carrier is booked on a dock door for a slot. Status `SCHEDULED → ARRIVED → AT_DOCK → COMPLETED`, or `CANCELLED` / `NO_SHOW` (a reason of 5 or more characters is required). Two live appointments cannot overlap on one door (checked under a lock on the door).
3. **Receiving:** each line is split into good, damaged and held-for-inspection stock, each posted in its own status. A shortfall, overage, damage or other exception is recorded. Receipt documents (evidence) can be attached.
4. **Inspection:** held stock is cleared by a different person (right `WAREHOUSING_QC_RELEASE`).
5. **Put-away:** stock on a dock or staging location gets a put-away task (created by the 5-minute sync or on demand). A destination must be an active storage location, must not hold another client's stock, and must have room where a capacity is set.

Lot and serial items: a receipt creates or finds the lot (number, expiry), and serial items must carry one serial per unit; a receipt with wrong serials leaves no stock behind (one transaction).

## 2. Stock positions and statuses
A position is item × location × lot × status. Statuses `AVAILABLE`, `QUARANTINE`, `DAMAGED`, `BLOCKED`. Only AVAILABLE stock can be allocated; all four statuses accrue storage, because held and damaged goods still occupy space. Thresholds (minimum and maximum, per item with warehouse overrides) raise stock alerts `OPEN → ACKNOWLEDGED → RESOLVED` (resolved by the system when stock recovers, or by a person with a note).

**Recall trace (0944).** `GET /lots/{id}/trace` (READ) lists, for one lot, where it sits now, every order and customer that held it, and every movement, with a flag when the movements do not add up to what is on hand. Read only; the All lots screen has a Trace button, and the trace can be downloaded as CSV (0947).

## 3. Outbound
`PENDING → PICKING → PACKED → SHIPPED`, or `CANCELLED` (releases any allocation first).
- **Start picking** allocates stock. For lot items allocation is **first-expiry-first-out**; blocked, expired and short-dated lots are skipped (never allocated automatically). Without enough, a partial allocation and a backorder can be planned (`WhseSplitPlan`, V621).
- **Pick tasks:** one stop per allocation on a walk; a person claims, does it, completes it. A short pick (`SHORT`) needs a note of 5 or more characters and is later resolved (`SHORT_CLOSED`). Picking does not move stock; shipping does.
- **Pack:** optional numbered packages with a gross weight and a label; once an order has packages, everything that ships must be in one. An order with none is marked packed as before.
- **Ship:** posts one PICK movement per lot, so the ledger shows which batches left.
- **Dispatch manifest:** `OPEN → LOADING → DISPATCHED` (vehicle and driver required to load); dispatching ships every order on it; proof of delivery is recorded.

## 4. Returns (RMA)
`EXPECTED → RECEIVING → CLOSED` or `CANCELLED`. Received line by line into restocked, held or damaged stock with RETURN movements. A return linked to a shipped order can never bring back more than that order shipped, counting what earlier returns already took back.

## 5. Cycle counts
`COUNTING → IN_REVIEW → CLOSED` (or `CANCELLED`). A session freezes the system quantity of chosen positions. Line states `OPEN → COUNTED → MATCHED` or `PENDING_APPROVAL → APPLIED`; a rejected variance goes to `RECOUNT`; a position that moved after freezing is `STALE` and must be counted again, so a count never overwrites a legitimate movement. Accuracy is the share of lines whose first count matched.

## 6. Adjustments
Allocation is first-expiry-first-out by default; while an order is PICKING and before picking starts, a person with `WAREHOUSING_ALLOCATE_MANUAL` (or MANAGE or ADMIN) can choose the positions for one line instead (0953; the pick tasks are rebuilt and the choice is audited).

Manual adjustments apply at once unless the warehouse sets a threshold; above it a second person decides (`PENDING → APPLIED / REJECTED / CANCELLED`).

## 7. Replenishment and slotting
- A **rule** gives a pick face a minimum and maximum for an item. `sync` creates move tasks when stock at the face (less what is already on its way) is below the minimum.
- **Slotting** classes items by pick volume (A: the items making up the first 80% of units, B: the next 15%, C: the rest) and suggests moves into empty storage locations nearer the front of the pick walk. Nothing moves until someone does the task.

## 8. Scanning
`GET /scan/resolve` turns whatever a scanner or keyboard typed (item SKU, barcode, location barcode, lot, serial) into the thing it names. Matching is exact apart from case. A code that matches several things (the same SKU for two clients) returns a list and the screen asks which one. There is no guessing.

## 9. Floor map
Locations sit on a grid; a generator creates a block of racking in one go; moving a location to another cell is allowed.

## 10. Events out
Four events go through the transactional outbox (written in the same transaction as the change, so a rollback removes the event): `inbound.received`, `outbound.picking_started`, `outbound.shipped`, `outbound.cancelled`. Details in `W_06`.
