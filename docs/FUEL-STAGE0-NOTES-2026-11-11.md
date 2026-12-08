# Fuel Stage 0 (integrity patch): notes and manual checks

Patches: 0743 (backend, migration V648, backend tests) then 0744 (web). Apply in order with `git am -3`.

## What changed
| Defect | Fix |
|---|---|
| D1 delivery completed twice | State machine in `FuelDelivery`; `completeDelivery` refuses unless SCHEDULED/IN_TRANSIT, before touching the tank |
| D2 negative quantities | `@Positive` on litres/price/capacity, dip >= 0, threshold 0-100; tank `addStock`/`removeStock` refuse <= 0 |
| D3 cross-tenant | Fleet fuel-dispatch handler loads vehicle tenant-scoped; supplier and customer ids checked against the tenant |
| D4 no lifecycle/correction | New `POST /deliveries/{id}/dispatch`, `/cancel` (the Deliveries screen already called them; they did not exist). New `POST /receipts|dispatches|deliveries/{id}/reverse` with mandatory reason, audit columns, stock restored |
| D6 concurrency | `PESSIMISTIC_WRITE` row lock on tank and delivery for every stock-changing call; existing handlers turn lock conflicts into a friendly 409 |
| D7 tests | 3 backend test classes, 1 web test file |

Reversed rows stay in the lists (audit) but are excluded from usage report, margin, supplier statement, forecast and FuelFacade.

## Known limits
- Java parse-checked only; `mvn test` has not been run. Run `mvn -q -Dtest='Fuel*Test' test` first.
- Reversing a dispatch does NOT remove the Fleet fill-up it created (the dialog says so). Needs a reversal event in a later stage.
- Reversing a receipt leaves the tank's weighted-average cost unchanged; reversing a dispatch/delivery restores litres at the existing average.
- No approval step on reversals yet (FUEL_MANAGE + reason + audit columns). Add a threshold rule via Approvals if wanted.
- D5 (invoicing hand-off) is not in Stage 0; it is Stage 2.

## Manual checks (key in, expect)
1. Tank "Diesel 1", capacity 10000, receive 5000 L @ R20 -> level 5000.
2. Receive -100 L -> refused "Litres received must be greater than zero".
3. Dispatch -50 L -> refused. Dispatch 0 -> refused.
4. Schedule delivery 1000 L, mark in transit (driver Sipho, CA 123-456), complete 1000 L -> tank 4000, receipt number issued.
5. Complete the same delivery again (second tab, or API) -> refused "Cannot complete a delivery that is delivered"; tank still 4000.
6. Cancel a delivered delivery -> refused. Cancel a scheduled one -> Cancelled; complete it -> refused.
7. Reverse the delivered delivery, reason "Wrong tank" -> status Reversed, tank back to 5000; reversing again -> refused. Reason "abc" -> button disabled.
8. Reverse the 5000 L receipt while the tank holds 4000 -> refused (fuel already used). After step 7 (5000 L) it works and the tank goes to 0.
9. Reports: reversed rows absent from the month's usage totals; "Show reversed" shows them muted.
10. Two tenants: tenant B cannot reverse tenant A's receipt by id (404).
11. Dispatch to a vehicle id from another tenant -> no fill-up created on the other tenant's vehicle.
