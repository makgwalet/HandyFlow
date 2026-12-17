# Stock count and variance approval in Supply Chain: design (decisions OD-07 and OD-09)

Status: design only. No code changed. Written 2026-12-17.
This belongs in Supply Chain, which owns stock once a tenant's stock source is Supply Chain. POS only links to it.

## 1. What the owner decided (2026-12-17)

- A count variance of **R500 or more per line** needs a manager. The figure is the absolute value at valuation cost. Below R500 the counter submits normally.
- The counter cannot approve their own count.
- The approver needs a variance-approve permission (the owner named `SUPPLY_CHAIN_VARIANCE_APPROVE` "or the equivalent existing permission"; the repository's naming is `SCM_...`, see Q3).
- The record keeps expected quantity, counted quantity, variance quantity, valuation basis, amount, reason and approval.
- A rejected variance goes back for investigation and **never silently adjusts stock**.
- Suspected theft, fraud, repeated variance or controlled items need manager review at **any** value.
- **Blind counts** hide the expected quantity from the counter.

## 2. What exists today

| Question | Today | Where |
|---|---|---|
| Is there a stock count? | **No.** No count, no variance, no approval anywhere in Supply Chain. | `supplychain` |
| How is a quantity corrected? | `POST /supply-chain/inventory/opening` (`SCM_INVENTORY`) sets a quantity directly and writes an OPENING movement. No reason, no approval, no limit, and it can be repeated at any time. | `ScmService.openingStock` |
| Stock record | Quantity on hand, reserved, in transit, reorder levels, **average cost**, last cost, bin, lot and expiry flags. | `ScInventory` |
| Movement history | One row per change with type, change, before, after, unit cost, reference, user. A count adjustment fits here with a new type. | `ScStockMovement` |
| POS in POS-stock mode | Has its own draft-then-apply adjustment (stocktakes, damage, theft) with POS_MANAGE and no threshold. It is refused once the tenant's stock source is Supply Chain. | `PosService.createAdjustment`, `requirePosStock` |
| Separation of duties | Platform rule: refused when someone else holds the checking permission; **allowed and audited when nobody else does**, so a one-person company is not locked out. | `ScmSeparationOfDuties`, `SeparationOfDutiesChecker` |
| Permissions | `SCM_*` set seeded by migration (for example `SCM_QUALITY_MANAGE`, `SCM_RETURN_APPROVE`). A new one needs a migration and the catalogue coverage test. | `V760__scm_permissions_seed.sql` |
| Ledger | Supply Chain does not post to Accounting (no accounting calls found in the module). A count adjustment would change quantity and cost of stock but post nothing. | `supplychain` |

## 3. Findings

1. **The control does not exist yet**; this is a new Supply Chain feature, not a POS change.
2. **`inventory/opening` is a bypass.** It sets any quantity with no reason and no approval. A variance control is weak while it stays open to any holder of `SCM_INVENTORY`. After counts exist it should be limited to items with no movements, or require the same approval.
3. **The platform sole-approver exception conflicts with the owner's rule.** The owner says the counter cannot approve their own count. The platform rule would let a one-person business do so (audited). Following the owner strictly means a one-person business cannot approve a count above R500 until a second person holds the permission (Q12).
4. **Stock moves while it is counted.** If a count snapshot says 10 and a sale takes 2 before approval, setting the quantity to the counted figure would erase that sale. The adjustment must be the variance (counted minus the snapshot) added to the current quantity, never "set to counted".
5. **"Controlled items" and "repeated variance" have no data yet.** Controlled needs a flag on the stock record. Repeated needs a rule (Q13).
6. **No ledger effect.** The adjustment changes stock quantity and its value in Supply Chain; any shrinkage expense in Accounting waits for the cost-of-sales work (OD-05).

## 4. Design

### 4.1 Records

`sc_stock_counts` (one count of one location): number (`CNT-000001`), location, status, `blind` flag, created by and at, submitted by and at, closed at, notes.
Status: `DRAFT` (lines being counted) to `SUBMITTED` (waiting for review, or straight to `CLOSED` when nothing needs review) to `CLOSED`; or `CANCELLED`. A closed count is never edited.

`sc_stock_count_lines`: count, stock record, catalogue item; **expected quantity (snapshot at the moment the line is opened)**; counted quantity; variance quantity (counted minus expected); **valuation basis** (`AVG_COST`) and **unit cost at the snapshot**; variance amount (variance times unit cost, signed; the rule uses the absolute value); reason code; `review_required` and why; line status; reviewer, review time, review note; adjustment movement id.
Line status: `COUNTED`, `NO_VARIANCE`, `AUTO_ACCEPTED`, `NEEDS_REVIEW`, `APPROVED`, `REJECTED_INVESTIGATE`.
Unique: one line per count and stock record.

Amounts are stored as the snapshot values, so a later cost change never rewrites an old count.

### 4.2 Rules (pure, tested without a database)

- `variance = counted - expected`; `amount = variance x unit cost at snapshot`.
- **Needs review** when any of: `abs(amount) >= threshold` (default R500, a per-tenant setting, never below zero); reason code is `SUSPECTED_THEFT` or `SUSPECTED_FRAUD`; the item is flagged controlled; the item has had a variance in each of the last N counts (default N=3, Q13). The reason for review is stored on the line.
- **Not needing review:** a zero variance; or a nonzero variance below the threshold with none of the flags. Those are applied when the count is submitted.
- **Approval:** needs the approve permission; the approver must not be the counter (Q12 for the one-person case); a reason note is required to reject. An approval applies the adjustment; a rejection never does.
- **Rejection** sets the line to `REJECTED_INVESTIGATE`. Stock is not changed. The line stays on a manager's list until a new count of that item is submitted. Nothing adjusts it silently, including a later opening-stock call (once Finding 2 is fixed).
- **Applying:** under the stock record lock, add the variance to the current quantity, write a movement of type `COUNT_ADJUSTMENT` referencing the count (type, id, number), and store the movement id on the line. Applying twice is impossible: a line with a movement id is skipped.
- **Blind:** when the count is blind, the response omits expected quantity and variance for anyone who is not a reviewer, until the count is submitted. The server omits them; the screen does not merely hide them.

### 4.3 Permissions

- `SCM_COUNT`: create and fill counts, submit.
- `SCM_VARIANCE_APPROVE`: review and approve or reject (name per Q3).
- Reading counts: `SCM_READ`.
- A new migration seeds both, in the style of V760, and the catalogue coverage test is updated.

### 4.4 Audit

Every state change and every approve or reject is written to the audit trail with the numbers (expected, counted, amount, reason, reviewer).

## 5. Slices (each independently testable)

- **SC1 (BUILT in 0735):** the pure rules and tests (threshold, flags, blind masking, apply-delta). No database.
- **SC2 (BUILT in 0736, except that the adjustment reuses the existing ADJUSTMENT_UP and ADJUSTMENT_DOWN movement types, so no new `COUNT_ADJUSTMENT` type is added):** migration (tables, permissions, `controlled` flag on the stock record, a tenant setting for the threshold, default R500), entities, repositories.
- **SC3 (BUILT in 0737):** service: create, record counts, submit, approve, reject, apply; separation of duties; audit.
- **SC4 (BUILT in 0738):** routes and permission tests.
- **SC5 (BUILT in 0739):** screens: count list, count sheet (blind aware), review list, rejected-for-investigation list.
- **SC6 (BUILT in 0740):** close the `inventory/opening` bypass; POS Stock tab links to counts when the stock source is Supply Chain.

Everything is off in the sense that no count exists until someone creates one; no existing behaviour changes before SC6.

## 6. Questions

- **Q1 (open since earlier):** does R500 also apply to the till's cash variance at cash-up? Default: no.
- **Q3:** name the permission `SCM_VARIANCE_APPROVE` (repo naming) rather than `SUPPLY_CHAIN_VARIANCE_APPROVE`? Default: yes.
- **Q12:** for a one-person business, may the counter approve their own count above R500 (audited, as the platform rule allows), or must a second person hold the permission? Default: follow your rule strictly (a second person is required).
- **Q13:** "repeated variance": what counts? Default: a nonzero variance on the same item in each of the last 3 counts.
- **Q14:** should the R500 threshold be editable per business, or fixed? Default: editable setting, starting at R500.

## 7. Not verified

Read from the code only; nothing was run. I did not confirm how other modules' approval screens are built, so the review list in SC5 should copy an existing one rather than invent a layout. I found no accounting calls in Supply Chain but did not read every file in it.

## 8. Routes (built in 0738)

All under `/api/v1/supply-chain/stock-counts`. Each also needs the Supply Chain module on the plan. Reading: `SCM_READ`, `SCM_COUNT`, `SCM_VARIANCE_APPROVE` or `SCM_ADMIN`; counting: `SCM_COUNT` or `SCM_ADMIN`; approving and settings: `SCM_VARIANCE_APPROVE` or `SCM_ADMIN`.

| Route | Needs | What it does |
|---|---|---|
| `GET /` | read | the 100 most recent counts |
| `GET /{id}` | read | one count; a blind draft hides expected, variance, value and verdict unless the caller can approve |
| `POST /` | count | open a count `{locationId, blind, notes, catalogueItemIds?}` |
| `PUT /{id}/counts` | count | record `{entries:[{lineId, countedQty, reasonCode}]}` on a draft |
| `POST /{id}/submit` | count | submit; small differences applied now, the rest wait |
| `POST /{id}/cancel` | count | cancel a draft |
| `GET /review` | approve | lines waiting for a manager |
| `GET /investigate` | approve | rejected variances not counted again since |
| `POST /lines/{lineId}/approve` | approve | `{note?}`; 409 SAME_PERSON for the counter |
| `POST /lines/{lineId}/reject` | approve | `{note}` required |
| `GET /policy`, `PUT /policy` | read, approve | `{varianceThreshold, repeatCounts}` |
