# Usage metering and billing: what exists, what is missing

31 December 2026, read from the code at commit `920696656`. Read only: nothing was changed or run against customer data.
Paths are under `platform/src/main/java/za/co/handyflow/platform`.

**Built later the same day (V1547): steps 1 to 6 of section 6.** `docs/billing/BILLING_ENGINE.md`, *Counting usage*, says how it works now. What follows describes the code before that.

| Gap | Now |
|---|---|
| G1 to G4, G6 to G11 | Closed. Auditors and recruiters are counted by the work they did instead of being named; the job runs just after the month instead of at 23:30 on its last day |
| G5, the last month | Closed for a module that is given up. A company that leaves altogether gets no closing invoice by itself: its numbers stay visible under *Usage counted* |
| G12, storage and messages | Open |

## 1. Summary

- The billing engine can calculate extra units, but **no module's units are counted for it**. A tier with "+R20 a client" charges the base price only.
- Much of what a metering system needs is already there. The work is to connect it, not to build a second one.
- Three faults must be fixed at the same time, otherwise extra units would be charged wrongly: owners counted as auditors (G3), the last month lost on cancellation (G5), and extra units of a yearly price charged once a year (G6).

## 2. What is already there

| Needed | State | Where |
|---|---|---|
| Prices with a start date and an approver | **Done** | `module_tier_prices`; the database refuses the same person twice |
| Price per extra unit, included number | **Done** | `unit_name`, `unit_amount`, `units_included` |
| The price a company agreed to is frozen | **Done** | `tenant_module_subscriptions.price_snapshot` and unit columns |
| The arithmetic | **Done** | `InvoiceMath.price`, `InvoiceMath.extra` |
| A monthly reading per company | **Partly** | `billing_meter_readings`, one row per company, meter and month. Used only for `ACTIVE_WORKERS` |
| One invoice a month, safe to repeat | **Done** | `ux_billing_invoices_month`, company row locked, `SchedulerLease` |
| One company's failure does not stop the others | **Done** | `MonthlyBillingRun`: retried on days 1 to 5, reported to the platform inbox |
| Days and tier changes in the middle of a month | **Done** | `owed()`, `billing_unbilled_periods` |
| Corrections | **Done** | Void, and credit notes with a second person |
| Warnings at 80% and 90% | **Partly** | `UsageRules.level`. Shown and logged; no message to the customer |
| Upgrade only after the customer agrees | **Done** | Preview, then confirm (`ChangeService`) |
| Cheapest tier shown | **Partly** | Internal Audit only, by limits and not by price |

## 3. Gaps

| # | Gap | Evidence | Effect | Priority |
|---|---|---|---|---|
| G1 | No units reach the price | `ModuleTierService.change()` passes `null` as quantity; `InvoiceMath.price` then returns the base | Extra units are free, silently | P0 |
| G2 | "Not counted" and "zero" look the same | The same line; also workers: *"Null when nobody was counted, so nothing is charged"* (`BillingStateReader.workers`) | Lost income that nobody sees | P0 |
| G3 | People are counted by their rights | `AuditEntitlementService.usage()` counts everyone with any `AUDIT_` right. In a migrated database the OWNER role has 32 of them and ADMINISTRATOR 27. Committee and read-only people count too | The owner would pay for an auditor seat, and the same in every module counted this way | P0 |
| G4 | The quantity is fixed when the tier is chosen | `tenant_module_subscriptions.quantity` | Growth after that day is never charged | P0 |
| G5 | The last month is lost | `MODULES_SQL` reads modules that are active now; `WHO_SQL` skips cancelled companies | Extra units charged afterwards are never billed for a module or company that left | P1 |
| G6 | Yearly prices | `termsOn` works out one total for the period, and `due()` charges it once a year | Extra units would be charged once instead of monthly | P1 |
| G7 | Extra units would get the module's discount | They are part of the module line, which `less(discounts…)` reduces | Up to 20% less than the listed unit price | P1 (decision) |
| G8 | Recruiters and auditors are not named anywhere | Recruitment Agency has no staff table; Internal Audit has people per engagement and an optional yearly capacity list (`audit_auditor_capacity`), made for planning | Nothing correct to count | P0 for these two |
| G9 | A collector need not be linked to a user | `collagency_collectors.user_id` may be empty | The person can't be matched to a platform seat | P1 |
| G10 | Nobody retries after the 5th | `MonthlyBillingRun` cron `1-5` | A missing count on the 5th means no invoice that month until staff act | P1 |
| G11 | The preview doesn't know extra units | `ChangeService` compares agreed prices only | The customer sees a price that is too low | P1 |
| G12 | Storage and messages are not added up | `UsageService.meters`: both are `null` on purpose | Can't be limited or charged yet | P2 |

## 4. What each module can count today

| Module | Source | Ready? |
|---|---|---|
| Accountant | `acc_clients` and `acc_client_lifecycle`; daily counts already in `acc_usage_snapshots` | Nearly. Today's count includes paused clients |
| Auditor Practice | `ap_members` (always linked to a user, `active`, role) | Yes |
| Booking Agency | `booka_agency_clients.status` | Yes |
| Collections Agency | `collagency_collectors.active`; limits and extra prices in `collagency_tier_limits` | Yes, after G9. The extra price there is a second copy of the one in the price book: use one |
| Debt Collection | `debtcollection_cases.status` | Yes |
| External Audit | `external_audit_engagements.started_at` | Yes |
| Legal / Compliance | `legal_entities.status` | Yes. Shared with Internal Audit's limit |
| Payroll Bureau | `pay_payslips` with `pay_runs` (`FINALISED`, `pay_date`) | Yes |
| Internal Audit | None that is right | No: G3, G8 |
| Recruitment Agency | None | No: G8 |

## 5. Proposed design: extend, not rebuild

```
module            shared.UsageMeter (new)     billing_meter_readings (extended)     InvoiceEngine
its own tables -> "clients on 31 January" ->  one row per company, meter, month -> base line + extra-units line
```

1. **`shared.UsageMeter`**, an interface like the existing `TierLimitGate` and `WorkerApp`. Each module gives its key, its unit and the count for a company and a date. The module keeps its own rules; billing never reads a module's tables.
2. **`billing_meter_readings` gets** `source` (`COUNTED` or `ENTERED`), `invoice_id` and `detail` (which records were counted, without personal data). Meter names look like `accountant.CLIENTS`. A row on an invoice can't be changed.
3. **A month-end job** with `SchedulerLease` writes the readings on the last day at 23:30. A missed run is made up on the 1st. Past dates can't always be counted again, so a missing reading is an error and not a zero.
4. **A separate invoice line** `UNITS`: "Accountant, extra clients in January 2027: 6 x R20". One month in arrears, like workers.
5. **A missing reading stops that company's invoice.** It joins the existing failed list and is tried again. Staff can enter the number by hand, recorded with their name. After the 5th an open item stays in the platform inbox until it is solved (G10).
6. **A module or company that leaves** gets its last reading on the last paid day and one closing invoice (G5).
7. **The change preview** adds last month's extra units, and shows the cheapest tier.

**Not proposed:** a separate ledger of every event. The counts come from records that already exist, each with its own history, and a second history could disagree with them. `usage_events` stays for what is counted as it happens (invoices, quotes).

## 6. Order of work

| Step | What | Depends on |
|---|---|---|
| 1 | Hide the ten modules; block adding a hidden module on the server | Owner's yes |
| 2 | `UsageMeter`, readings, month-end job, `UNITS` line, missing reading stops the invoice | |
| 3 | One rule for counting seats, module-paid seats excluded | Step 2, seat rules document |
| 4 | Meters: Auditor Practice, Accountant, Booking Agency, Debt Collection, Legal / Compliance, External Audit, Payroll Bureau, Collections Agency | Step 2 |
| 5 | Named auditors and recruiters, then their meters | Step 3 |
| 6 | Warnings to customers, cheapest tier, preview | Step 4 |
| 7 | Load prices, second person approves, un-hide one module at a time | Steps 2 to 6 for that module, faults in its audit fixed |

Run the counting for at least one month without charging, and compare it with what customers expect, before step 7.

## 7. Tests to write

- No reading: no invoice, company on the failed list. Reading of zero: invoice with the base price only.
- Exactly the included number, one above, and a run that is repeated: one line, once.
- The owner with every right and no named seat is not counted.
- Module cancelled on the 10th: base to the end of the month, extra units on the closing invoice.
- Yearly price: base once, extra units monthly.
- Another company's records never change a count.
- A build check on the price book: the point where moving up is cheaper may not be above the next tier's included number.
