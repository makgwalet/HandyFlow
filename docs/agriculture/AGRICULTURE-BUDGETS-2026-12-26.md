# Agriculture budgets: season and date range (patches 1035 to 1037)

A budget is the money a farm plans to earn and spend in one season, per enterprise, set beside what actually happened. This is item B9 of the module plan ("budgets vs actual"). It does not replace the Profitability screen: it uses the same figures.

## What the owner chose (26 Dec 2026)

- A budget belongs to one **season** of one farm, with lines per **enterprise** (or "no enterprise").
- Lines are per **category**: revenue, and five kinds of direct cost (see below), compared with the actuals.
- One new right, `AGRICULTURE_BUDGET_MANAGE`, granted to nobody until the owner assigns it. Seeing a budget needs `AGRICULTURE_FINANCE` and `INVOICE_READ`, the same as the Profitability screen, because the actuals include revenue.
- The screen only **shows** an overspend. Nothing is blocked and no notification is sent.

## What a line means

| Category | Actual is |
|---|---|
| Revenue | Sales allocated to the season's crop cycles, ex-VAT and net of credit notes (as on Profitability) |
| Feed, health, seed and inputs | The recorded costs the existing cost reports already count |
| Labour, Equipment, Fuel, Other direct costs | The cost ledger totals for those categories (reversals netted) |

Overheads, finance costs, depreciation and tax are not included, exactly as on Profitability. Actuals are worked out each time a budget is opened from the Profitability report of that season. **They are never stored**, so a cancelled invoice or a later credit note shows at once.

## How a budget moves

```
DRAFT --approve (a different person)--> APPROVED (locked) --revise--> a new DRAFT (revision 2, copied lines)
                                                  \--> SUPERSEDED when the new draft is approved
```

- Only a draft can have its lines written or be deleted. The lines you send replace the lines held.
- **The person who last wrote the lines cannot approve them.** This uses the platform separation-of-duties check (`SeparationOfDutiesChecker`) with the permission `AGRICULTURE_BUDGET_MANAGE`: a different holder must approve; if nobody else holds the right, the same person is allowed and an audit event records the exception. Whoever writes the lines last becomes the "preparer", so a revision made by one person is approved by another.
- Approving replaces the season's earlier approved budget (it becomes SUPERSEDED and keeps its lines as they were). One draft and one approved budget per season at a time (database indexes).
- An approved budget is never edited in place. A revision is a new draft; the approved one stays in force until the draft is approved.

## What "over budget" means

A cost is **over** when the actual is above its budget; at the budget it is on budget. Revenue is **below plan** when under its budgeted amount, which is normal in a season still running. Money where no line was written is **not budgeted**. A line of zero is a budget ("plan to spend nothing"). No warning percentages are used: none were chosen by the owner, so none are invented.

## Period budgets for livestock (patch 1036)

Livestock is not tied to a season in the data, so a season budget cannot hold it. A **period budget** is the same thing for a **date range** the owner chooses (a financial year, say; at most 731 days, starting on or before it ends). Chosen 26 Dec 2026: date range, lines by enterprise and category, and actuals counted only from records dated inside the range.

What counts in a period budget, each **dated inside the range** (both end dates included):

| Category | Actual is |
|---|---|
| Feed, health, seed and inputs | Feed and health costs of the farm's animals and groups; the purchase price of an animal bought in the range. Breeding stock is capital, so its price is left out (as on Profitability) |
| Labour, Equipment, Fuel, Other direct costs | Cost-ledger entries aimed at an animal, a group or an enterprise, by the entry's date |
| Revenue | Sales aimed at an animal, a group or an enterprise, by the sale date, ex-VAT and net of credit notes |

- **Crop cycles are left out** of a period budget (their costs and sales belong to a season budget), so nothing is counted in both. The budget says how many such rows it left out.
- A ledger **reversal counts on its own date**: a cost entered in one range and reversed in the next is a cost in the first range and a negative cost in the second.
- Animals and groups are placed under the enterprise recorded on them; money aimed straight at an enterprise belongs to that enterprise; the rest is "No enterprise". Only the first 1000 animals, groups and sales are read; the budget says when that limit is reached.
- A season budget and a period budget follow exactly the same rules for states, approval, revising and locking. One draft and one approved budget per farm and date range (database indexes). Periods may overlap each other; the owner chooses the ranges.
- No new right: `AGRICULTURE_BUDGET_MANAGE` covers both kinds. V1516 grants nothing and every existing budget stays a season budget.
- The same revenue caveat applies: it needs the invoicing module, like the Profitability screen.

## Limits (read these)

- A season budget covers its **crop cycles only**; a period budget covers **livestock only**. A farm that wants a whole-farm view makes one of each and adds them by eye. A single combined budget was not asked for.
- A crop cycle is counted under the enterprise on the cycle; cycles with none are shown under "No enterprise".
- Labour hours that are recorded but not yet costed are not money, so labour is understated until they are costed. The Profitability notes about this are shown under a season budget.
- Revenue only shows if the invoicing module is on for the tenant.

## Rights

| Who | Needs | Can |
|---|---|---|
| See budgets and actuals | `AGRICULTURE_FINANCE` + `INVOICE_READ` | List, open |
| Write | the above + `AGRICULTURE_READ` + `AGRICULTURE_BUDGET_MANAGE` | Start a draft, write lines, approve (not their own lines), revise, delete a draft |

The role starting point "Season budget planner" carries `AGRICULTURE_READ`, `AGRICULTURE_FINANCE` and `AGRICULTURE_BUDGET_MANAGE`. The person also needs the Invoicing read right. Which farms a person may open is decided by the farm access guard from the URL (new record kind `BUDGET`, resolved through `ag_budgets`).

## Routes (7, under `/api/v1/agriculture`)

`GET /farms/{farmId}/budgets`, `GET /budgets/{id}`, `POST /farms/{farmId}/budgets`, `PUT /budgets/{id}/lines`, `POST /budgets/{id}/approve`, `POST /budgets/{id}/revise`, `DELETE /budgets/{id}`.

Pinned counts moved on purpose in 1035: 214 to 221 routes (A 43, B 8, C 151, D 19; FARM 51). Patch 1036 adds no routes (the create route takes a season or dates).

## Tables (V1515)

`ag_budgets` and `ag_budget_lines` (V1516 adds `kind`, `period_start`, `period_end` and makes `season_id` optional, tied together by a CHECK) (amount `NUMERIC(14,2)` at least 0; category and status limited by CHECK). V1515 registers the permission and grants it to **no role**, so nothing changes for anyone on the day it runs.

## Not built

Monthly phasing; a single budget that mixes crops and livestock; budget alerts or notifications; copying a budget to another season; printing a budget; a link to Accounting budgets (Agriculture budgets are a planning view, not a ledger).

## Print and export (patch 1037)

An open budget has **Print / PDF** and **Export CSV** buttons. Web only: no server change, no new route, no new right. Anyone who can see the budget can print it.

- Both carry the farm, budget name, what it covers (season or date range), revision, approval line (who and when, or "Draft, not approved"), the budget, actual, difference and used % per category for each enterprise and for the whole budget, direct costs and gross margin, the budget notes, the notes about the actuals, and the warning that overheads, finance costs, depreciation and tax are not included and that it is not net profit.
- Over budget and below plan are written as words, so a black-and-white printout reads correctly. A category with no budget line shows a dash, not zero.
- The printout escapes every typed value. The CSV writes money as plain numbers to two places and guards text that starts with = + - or @ against spreadsheet formulas. The file name is letters, digits and dashes only.
- The printout and file show the **last saved** lines, not what has been typed since. The screen says so while lines are being edited.
- If the browser blocks the print window the tab says so.
- Not run: a real browser print or a PDF save.

