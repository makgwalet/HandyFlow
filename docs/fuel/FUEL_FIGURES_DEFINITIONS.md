# Fuel: what the figures on Manager overview and Cost to serve mean

**For the owner to approve. Nothing is built from this yet.** Until then the two screens say "Could not load".

## What was found

| Address the screen calls | Found |
|---|---|
| `/fuel/dashboard` | The shape of the answer is still there (`DashboardResponse`, 11 November). The calculation is gone |
| `/fuel/dashboard/margin` | The same (`MarginResponse`) |
| `/fuel/dashboard/cost-to-serve` | The calculation and its tests are there (`FuelCostToServeService`). Only the address is gone |

On 17 November the dashboard summary was added. It uses the same two file names (`FuelDashboardController`, `FuelDashboardService`), so the older files were most likely written over. They came into Git on 22 November, after that, so Git never had them. They are not in the docs, the patches, or the HandyFlow folder on the owner's computer.

One place is left: IntelliJ on the computer where the patches were applied. Right-click `FuelDashboardService.java`, **Local History**, **Show History**, and look between 11 and 17 November. IntelliJ keeps only a few days unless that was changed.

## Rules for every figure

1. **Which loads.** Deliveries with status Delivered, by the day they were delivered, in South African time. Reversed and deleted loads do not count.
2. **Whose loads.** Only loads from tanks the person may see. *The calculation that is there today does not do this yet.*
3. **Without VAT.** Revenue is litres delivered x price a litre, rounded to the cent. It is the same amount as the invoice line before VAT.
4. **Cost of the fuel** is litres x the average cost of the tank at the moment of delivery, kept on the load. It is the figure that stock uses. Later purchases do not change it.
5. **Right.** Margin and cost to serve need `FUEL_MARGIN_READ` on the server. The overview needs `FUEL_READ`.

## Margin and cost to serve

| Figure | Definition |
|---|---|
| Revenue | Rule 3, added up |
| Margin | Revenue less the cost of the fuel |
| Margin % | Margin / revenue of the same loads |
| Margin a litre | Margin / litres of the same loads |
| Driver cost | Hours x the rate an hour in Settings. Hours run from loaded to delivered. If a time is missing, or it is more than 16 hours, the typical trip hours in Settings are used, and the load is counted as an estimate |
| Vehicle cost | Twice the distance of the site x the rate a km. A site without a distance adds nothing and is counted |
| Fixed cost | The amount a delivery in Settings |
| Overhead | The percentage in Settings x revenue |
| Net margin | Margin less those four |

### Worked example

Rates: driver R100 an hour, vehicle R5 a km, fixed R50, overhead 1%, typical trip 2 hours.

| Load | Customer | Litres | Price | Fuel cost | Loaded to delivered | Site |
|---|---|---|---|---|---|---|
| 1 | Mine | 1 000 | R22.00 | R20.00 | 3 hours | 40 km |
| 2 | Farm | 500 | R21.00 | R20.50 | not known | no distance |
| 3 | Farm | 300 | R21.00 | not known | not known | no distance |

| | Mine | Farm | Total |
|---|---|---|---|
| Revenue, loads with a known cost | 22 000 | 10 500 | 32 500 |
| Margin | 2 000 | 250 | 2 250 |
| Driver | 300 | 200 | 500 |
| Vehicle | 400 | 0 | 400 |
| Fixed | 50 | 50 | 100 |
| Overhead | 220 | 105 | 325 |
| **Net margin** | **1 030** | **-105** | **925** |
| Net a litre | R1.03 | -R0.21 | |

Load 3 is left out: revenue of R6 300 without a known cost.

## Manager overview

| Figure | Definition |
|---|---|
| On hand, reserved, available, capacity | The tanks list, added up by fuel. Available is on hand less reserved |
| Low tanks | At or below the tank's own low level, or 20% when it has none |
| Quotations, confirmed, part delivered | Orders with that status now |
| Delivered, not invoiced | The same list as the Invoicing tab: delivered, with no invoice or a failed one. Number, and value without VAT |
| Invoices that failed | Of those, the ones whose last try failed |
| On credit hold | Customer accounts on hold now |
| Compliance | Items past their last day, and items that end within 30 days |
| Loads today | Loads planned for today that are not cancelled. "Without tanker or driver": one of the two is missing |
| Supplier orders | Approved purchase orders that are not fully received |

## Decisions

| | Question | Recommended |
|---|---|---|
| F1 | A load without a known fuel cost. The two screens differ today: Overview says its revenue is counted, Cost to serve leaves it out | Leave it out of revenue, margin and % on both, and show it on its own line: "1 load of R6 300 has no known cost". Counted in, margin in the example looks like 5.8% instead of 6.9% |
| F2 | Credit notes on fuel invoices | Do not deduct them. The figures are about loads. Say so on the screen, and show how much of the revenue is invoiced |
| F3 | Truck stop, forecourt and other sales without a delivery | Leave them out here: these screens are about deliveries. The measure "Margin a litre" has them, so its total is higher. Say so on the screen |
| F4 | A person who may see only some depots | They see the margin of those depots only |

## How it will be checked

The example above as a test, against the real database. Revenue compared with the invoice lines that Invoicing made from the same loads. Cost compared with the stock ledger. A person with one of two depots. Another company.
