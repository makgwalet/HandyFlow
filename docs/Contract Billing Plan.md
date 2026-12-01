# Contract Billing Plan

Dec 1, 2026 · @Thabang

A review of the contract billing proposal against the HandyFlow code as it stands, and a phased plan to build it.

## 1. Verdict

**The direction is right; the plan as written is too big and partly rebuilds what exists.**

Right:

- Treating the accepted quote as the start of an agreement, not a one-off sale.
- Separating prepaid hours, minimum commitment and deposits. They have different money, VAT and ledger effects.
- Never crediting a breakdown automatically; billing snapshots; one invoice per charge source per period; disputes that hold only the disputed line.
- Invoicing owns tax, numbering, credits and payments; specialist modules own the work.

Needs changing:

- **Earthmoving already has most of the hire side**: deployments, contract rates per basis, meter readings and disputes, telematics, downtime per machine, extensions as signed addenda, a monthly billing run and drafts through Invoicing. The plan should extend that, not build a second one inside Invoicing.
- **Contracting already has versioned agreements**, change proposals, obligations and signatures. Contract versions and amendments belong there.
- **Thirteen engines with seven at P0 is not a plan you can finish.** They reduce to five data ideas (section 4).
- **The ownership table contradicts itself**: it gives hire-charge calculation to Earthmoving and a usage engine that applies contract rates to Invoicing. Two rate engines on one charge will disagree. Pick one owner per component (section 4).
- The name **billing** is taken: that package is HandyFlow's own subscription billing of tenants.

Built as below, it is worth doing: it makes Invoicing useful to every hire and service-contract module, and it retires three half-overlapping features (recurring schedules, retainers, variable-hours contracts).

## 2. What already exists

From reading the worktree code; not run.

| Proposal asks for | Exists today | Where | Gap |
| --- | --- | --- | --- |
| Quote accepted, invoiced in parts | Accept, convert, invoice by percentage | Invoicing quote billing | No link from quote to a contract |
| Recurring invoices | Daily, weekly, monthly, custom; review-as-draft; pause; edit lines; annual escalation; delayed queue | Invoicing recurring schedules | No quarterly/annual; no billing period on the invoice; one fixed set of lines |
| Usage with minimum per period | Variable-hours contract: rate per hour, minimum hours per cycle, log hours | Invoicing | One rate only; hours typed in, not from meters |
| Prepaid hours | Retainer: committed hours, log hours, 80% alert, overage invoice | Invoicing | Overage at same rate; single block; no top-up rule |
| Hire rates by basis | Daily, weekly, monthly, hourly, kilometre; included km; rate source recorded | Earthmoving contract rates | No overtime, weekend, holiday or night bands; no minimum hours |
| Meter readings and disputes | Readings, telematics, disputes with resolution | Earthmoving | Dispute does not yet hold just that charge on the invoice |
| Monthly hire billing | Billing run per month, pending charges, drafts one per customer, already-billed check | Earthmoving | Charges only; no once-off items or prepaid drawdown |
| Breakdowns | Downtime per machine: breakdown and maintenance hours | Earthmoving | No responsibility, no billing treatment, no approval |
| Extensions | Extension creates an addendum contract to sign | Earthmoving + Contracting | Billing schedule not updated from it |
| Agreement versions, signature, amendments | Contract versions, change proposals, obligations, signatures, approvals | Contracting | Not linked to billing |
| Approvals | Shared approvals engine | approvals | Ready to reuse |
| Credit notes by line, write-offs, refunds | Yes, with maker-checker | Invoicing | Ready to reuse |
| Public holidays | Public holiday calendar | shared | Ready for holiday rates |
| Idempotent runs | Billing run keys, once-only posting | Invoicing | Needs a key per agreement, component and period |

## 3. What to change in the proposal

| # | Proposal says | Change to | Why |
| --- | --- | --- | --- |
| 1 | 13 engines, 7 at P0 | 5 concepts, built in 4 phases, each phase ends with a real customer flow working | Ships something usable in weeks, not quarters |
| 2 | Contract Billing Engine owns contract versions and amendments | Contracting owns the agreement and its versions; Invoicing holds a billing plan that points at a contract version | No second contract store |
| 3 | Usage engine in Invoicing applies rates; Earthmoving also calculates hire charges | Each component has one rater: rated by the source module, or rated by the billing plan | Two rate engines on one charge will disagree |
| 4 | New “shared Billing” | Call it Billing plans inside Invoicing | billing is already the tenant subscription package |
| 5 | Build new recurring, retainer and usage engines | Fold existing recurring schedules, retainers and variable-hours contracts into billing plans; keep old screens as presets | Avoid three parallel systems |
| 6 | Meter and timesheet evidence engine in billing | Stays in Earthmoving and Fleet; Invoicing only sees approved quantities with a link to the evidence | Invoicing should not hold meter data |
| 7 | Disputes engine | A charge line has a status (open, disputed, approved); the period run invoices approved lines and carries disputed ones forward | Small change, same effect |
| 8 | Silent on VAT timing | Add VAT time-of-supply rules per component type (section 6) | Prepaid and deposit get this wrong easily |
| 9 | Silent on accounting | Deferred income for prepaid blocks, liability for deposits, revenue for shortfall | Accounting must reconcile |
| 10 | Silent on plan tiers | Billing plans in Growth and up, matching the invoicing pricing proposal | Fits existing entitlements |

## 4. Recommended design

Five concepts, all in Invoicing except where noted.

| Concept | What it is | Key fields |
| --- | --- | --- |
| Billing plan | The billing side of one agreement. Made from an accepted quote. Points at a Contracting contract version when there is one. | Customer, quote, contract version, start, end, invoice day, in advance or arrears, review before issue, status |
| Component | One thing the plan charges for | Kind (see below), rater (plan or source module), rate card, VAT class, period rule |
| Charge line | One chargeable amount for one period, from a component | Period, quantity, rate used, amount, source id, evidence link, status (open, disputed, approved, invoiced, credited) |
| Balance | Prepaid hours, minimum commitment or deposit held | Kind, opening amount, used, remaining, what happens when used up |
| Period run | Turns approved charge lines for a period into one draft invoice | Plan, period, snapshot of rates and lines, invoice id, unique key (plan, period) |

Component kinds:

| Kind | Example | Charged when |
| --- | --- | --- |
| Once-off | Site establishment, de-establishment, transport | On start, on end, on a date or on an event |
| Fixed recurring | Monthly rental, monthly support fee | Each period, in advance or arrears |
| Usage | Hours, days, km, litres | Each period from approved quantities |
| Rate band | Overtime, weekend, public holiday, night shift | Usage above a threshold or in a time band, at a multiplier or own rate |
| Minimum | 150 hours a month | Shortfall line when usage is below it |
| Prepaid block | 100 hours paid up front | Invoiced once; usage draws it down; rule when exhausted |
| Deposit | Security deposit | Held; applied or refunded at final settlement |
| Adjustment | Breakdown credit, standby, damage | Raised by a person or a source module; needs approval |

Who owns what:

| Job | Owner |
| --- | --- |
| Agreement, versions, signature, amendment | Contracting |
| Machines, deployment, meter readings, downtime and its cause | Earthmoving (Fleet, Fuel and others likewise) |
| Quantities per period, approved, with evidence | Source module, sent to Invoicing as charge lines |
| Rates: for modules that already rate (Earthmoving today) | Source module sends priced lines |
| Rates: for everyone else (security, cleaning, IT retainers) | Billing plan rate card |
| Once-off items, minimums, prepaid, deposits, period run, VAT, numbering, invoice, credits, payments | Invoicing |
| Approvals | Shared approvals engine |
| Ledger: deferred income, deposits, revenue | Accounting, from Invoicing events |

Rules that hold everywhere:

- A period run is keyed on plan and period; running it twice returns the same invoice.
- A charge line is keyed on its source id; sending it twice changes nothing.
- The run stores the rates and lines it used. Later rate changes need a contract amendment and apply from a date.
- An invoiced line is never edited; a change becomes an adjustment line next period or a credit note.
- The person who captures usage cannot approve a disputed line or approve the adjustment they raised.

## 5. The roller example, end to end

Illustrative figures only: R500 an hour, overtime R750, minimum 150 hours a month, 100 hours prepaid, establishment R25,000, de-establishment R20,000.

1. **Quote (Invoicing).** A quotes B: establishment, 100 prepaid hours, hire at R500/h for 4 months with a 150-hour monthly minimum, overtime R750/h, de-establishment.
2. **Accept (Invoicing, public link).** B accepts. Staff click Create billing plan; the plan copies the quote lines into components and keeps the link to the quote.
3. **Agreement (Contracting).** If a signed hire agreement is needed, Contracting makes it from a template; the plan points at the signed version.
4. **First invoice (Invoicing).** The plan raises establishment R25,000 and the prepaid block 100 h x R500 = R50,000 straight away.
5. **Deploy (Earthmoving).** The roller is deployed to B's site against the contract; start meter reading taken.
6. **Month 1 usage (Earthmoving).** 160 hours: 150 normal, 10 overtime. Readings approved. Earthmoving sends two charge lines to the plan: 150 normal hours, 10 overtime hours.
7. **Month 1 run (Invoicing).** Draft invoice: 100 hours drawn from the prepaid block (shown at R0, balance now 0); 50 hours x R500 = R25,000; 10 overtime x R750 = R7,500. Minimum met. Reviewed, approved, issued.
8. **Month 2 breakdown (Earthmoving).** Roller down 2 days, cause hydraulic failure, responsibility A. Earthmoving proposes an adjustment under the agreed rule (for example, minimum reduced pro rata, no standby). A second person approves.
9. **Month 2 dispute.** B disputes 6 hours. That line is held; the other lines are invoiced; the 6 hours follow when the dispute is settled.
10. **Extension (Contracting).** B extends one month. The signed addendum moves the plan's end date; month 5 is billed like the others.
11. **Off-hire and final (both).** Roller returned; end reading taken. Final run: last usage, de-establishment R20,000, any disputed hours settled, deposit applied or refunded, unused prepaid handled per the agreement.

## 6. Prepaid, commitment, deposit: money and VAT

The proposal is right that these differ. This is how each should behave. The VAT column is the general South African position as I understand it; confirm it with a tax adviser before building.

|  | Prepaid hours | Minimum commitment | Security deposit |
| --- | --- | --- | --- |
| What B owes | The block, up front | At least the minimum per period, whatever is used | An amount held as security |
| Invoice | Tax invoice for the block when raised | Shortfall line on the period invoice | None; a deposit receipt |
| VAT | Charged on the block; not again when hours are drawn down | Charged on the shortfall | Generally none while held; due when applied to a charge or kept |
| Ledger | Deferred income, released as hours are used | Revenue in the period | Liability until applied or refunded |
| When used up | Plan rule: bill extra hours at rate, require a new block, or switch to usage billing | n/a | n/a |
| At the end | Unused hours: forfeit, refund or credit, per agreement | Final shortfall if measured over the whole term | Applied to the final invoice or refunded (refund uses existing maker-checker) |

Also: hire of equipment is a periodic supply, so VAT generally falls due when each payment becomes due or is received, whichever is earlier. The period run's invoice date and due date need to follow that, not just the date the run happened to execute.

## 7. Build order

Each phase ends with a real flow you can click through.

| Phase | Builds | Done when |
| --- | --- | --- |
| 1. Plans and period runs | Billing plan from an accepted quote; components: once-off, fixed recurring, usage with typed quantities, minimum; charge lines with status; period run with snapshot and unique key; draft for review; plan screen (overview, components, periods, invoices, history) | A cleaning or security company bills a monthly fee plus extra call-outs for 3 months, and a roller is billed from typed hours. Running a period twice gives one invoice. |
| 2. Balances and rate bands | Prepaid blocks with drawdown and exhausted rule; deposits; final settlement; overtime, weekend, public holiday and night bands; part-period rules; extension and off-hire from a Contracting amendment | The roller example in section 5, with typed hours, runs from quote to final settlement, including early off-hire. |
| 3. Earthmoving feeds the plan | Earthmoving's monthly run sends priced lines to the plan instead of making its own drafts; downtime gets cause, responsibility and a proposed adjustment with approval; meter disputes hold their line | The roller example runs from meter readings, with a breakdown and a dispute, and no hours are typed in Invoicing. |
| 4. Fold in and widen | Move recurring schedules, retainers and variable-hours contracts into plans (old screens become presets); customer usage sign-off on a public link; reports: contract value left, unbilled usage, deferred income; Fleet (km) and Fuel (litres) feeds | No customer uses the old schedule tables; a second module bills through plans. |

Not in these phases: multi-entity, own sending domain, forecasting beyond the reports in phase 4.

## 8. Decisions needed and risks

Decisions before phase 1:

| # | Decision | My recommendation |
| --- | --- | --- |
| D1 | Who rates hire charges | Earthmoving keeps rating its own charges; plans rate only for modules that do not |
| D2 | Default when a prepaid block runs out | Bill extra hours at the usage rate and alert; tenant can choose another rule per plan |
| D3 | Overtime measured per day or per period | Per day above a set number of hours, with a per-period option |
| D4 | Breakdown default by responsibility | Supplier fault: no charge and minimum reduced pro rata; customer fault: chargeable; always needs approval |
| D5 | Part periods | Calendar days in the month |
| D6 | In advance or arrears | Fixed items in advance, usage in arrears |
| D7 | Which plan tier | Growth and up |
| D8 | Old recurring, retainer and variable-hours screens | Keep working until phase 4, then migrate |

Risks:

- **Double drafts in phase 3.** Earthmoving's own draft invoices and plan runs could both bill the same hours. Turn one off per tenant with a switch, and key lines on Earthmoving charge ids.
- **VAT and accounting mistakes** on prepaid and deposits. Get the section 6 table confirmed and add golden tests.
- **Scope creep.** Every industry will ask for its own rule. Keep component kinds fixed; add parameters, not kinds.
- **Migration** of live recurring schedules in phase 4 must not skip or double a run. Migrate between runs, with a dry run first.
- **Approval fatigue.** Approving every month's invoice for every plan is a lot of clicks; allow auto-issue when no line is disputed or adjusted.
