# Warehousing: set-up and user guides

## A. Administrator set-up
1. **Activate the module** and grant roles: READ for viewers, MANAGE for warehouse staff, ADMIN for the module administrator, and the approval rights deliberately (ADJUST_APPROVE, COUNT_APPROVE, QC_RELEASE, TARIFF_APPROVE, BILLING_APPROVE). Give approval rights to someone other than the person who normally prepares.
2. **Settings:** choose the operating model and industry profile.
3. **Warehouse and floor:** confirm the `MAIN` warehouse (or create more), create locations (or generate a block of racking on the floor map), mark docks and staging, set capacities, print location barcodes.
4. **Clients (3PL or hybrid):** create each client, then invite portal users.
5. **Items:** create each client's items; set lot, expiry and serial tracking, barcodes, thresholds.
6. **Tariffs:** create effective-dated tariffs, free days, minimum charge, billable-day rules and holidays. Decide whether tariff approval is on.
7. **Controls:** set the adjustment approval threshold.
8. **Alerts:** set minimum and maximum levels; replenishment rules for pick faces.
9. **Webhooks (optional):** register an address, keep the secret, send a test `ping`.
10. **Practice client first:** one shipment received, one order shipped, one invoice prepared and approved by a different person, then check the ledger entry (`1100`, `4000`, `2100`).

## B. Warehouse operator
| I want to | Where |
| --- | --- |
| Receive a delivery | Inbound shipments, receive each line against a location; split good, damaged, held |
| Put stock away | Tasks (put-away); claim, do, complete |
| Pick an order | Orders → start picking; Tasks (pick); short picks need a note |
| Pack | Packing panel: create packages, add units, close with weight, print label |
| Load and dispatch | Dispatch: manifest, vehicle and driver, dispatch, record proof of delivery |
| Receive a return | Returns |
| Find something by scan | Scan field accepts item, barcode, location, lot or serial |
| Count | Cycle counts: count your lines; differences go to a second person |

## C. Supervisor or inventory controller
Approve adjustments, counts and inspections; resolve short picks; work the stock alerts; run slotting suggestions and replenishment sync; manage dock appointments.

## D. Billing clerk and finance approver
1. Check the **billable days** panel and tariffs.
2. **Prepare** an invoice for a client and period (DRAFT; nothing posts).
3. A **different person** reviews the accrual lines and approves (posts to the ledger) or rejects with a reason.
4. Record payments.
5. Look at **Approvals** for pending adjustments, tariff requests and invoices.

## E. Client portal user
Sign in from the invite link; choose a client; see stock, inbound shipments, outbound orders and issued invoices. A portal user sees nothing for a client without a grant.

## F. Tips
- "You don't have access to this client" in the portal means the grant is missing or revoked.
- A shipment, order or document can change warehouse only while it has had no effect.
- A past day is never re-priced; correct through an invoice credit.
- Quarantined and damaged stock still bills storage.
- Counts: if a position moved after the session froze it, the line is stale and must be counted again.
