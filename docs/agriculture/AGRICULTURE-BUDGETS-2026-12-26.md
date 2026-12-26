# Agriculture season budgets (patch 1035)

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

## Limits of this first version (read these)

- A season covers its **crop cycles only**. Livestock and enterprises are not tied to a season in the data, so they are **not in a season budget**. A livestock or whole-year budget would need a different design and a decision from the owner.
- A crop cycle is counted under the enterprise on the cycle; cycles with none are shown under "No enterprise".
- Labour hours that are recorded but not yet costed are not money, so labour is understated until they are costed. The Profitability notes about this are shown under the budget.
- Revenue only shows if the invoicing module is on for the tenant (the same as the Profitability screen).

## Rights

| Who | Needs | Can |
|---|---|---|
| See budgets and actuals | `AGRICULTURE_FINANCE` + `INVOICE_READ` | List, open |
| Write | the above + `AGRICULTURE_READ` + `AGRICULTURE_BUDGET_MANAGE` | Start a draft, write lines, approve (not their own lines), revise, delete a draft |

The role starting point "Season budget planner" carries `AGRICULTURE_READ`, `AGRICULTURE_FINANCE` and `AGRICULTURE_BUDGET_MANAGE`. The person also needs the Invoicing read right. Which farms a person may open is decided by the farm access guard from the URL (new record kind `BUDGET`, resolved through `ag_budgets`).

## Routes (7, under `/api/v1/agriculture`)

`GET /farms/{farmId}/budgets`, `GET /budgets/{id}`, `POST /farms/{farmId}/budgets`, `PUT /budgets/{id}/lines`, `POST /budgets/{id}/approve`, `POST /budgets/{id}/revise`, `DELETE /budgets/{id}`.

Pinned counts moved on purpose: 214 to 221 routes (A 43, B 8, C 151, D 19; FARM 51).

## Tables (V1515)

`ag_budgets` and `ag_budget_lines` (amount `NUMERIC(14,2)` at least 0; category and status limited by CHECK). V1515 registers the permission and grants it to **no role**, so nothing changes for anyone on the day it runs.

## Not built

Livestock and whole-year budgets; monthly phasing; budget alerts or notifications; copying a budget to another season; printing a budget; a link to Accounting budgets (Agriculture budgets are a planning view, not a ledger).
