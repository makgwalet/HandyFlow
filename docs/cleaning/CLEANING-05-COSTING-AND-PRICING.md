# HandyFlow Cleaning: contract costing and subscription pricing (8 Dec 2026)

Two different things, kept apart in code, tables, permissions and reports:
1. **Contract costing**: what a cleaning company charges its clients (the tenant's pricing).
2. **Subscription pricing**: what the cleaning company pays HandyFlow.

Not legal or tax advice. Wage figures and statutory percentages below are for illustration and must be confirmed by a labour or payroll adviser and loaded as approved rule data before use.

---

## Part 1: Contract costing engine

### 1.1 Regulatory position as checked on 8 Dec 2026

| Item | Finding | Confidence |
|---|---|---|
| Area A (metros incl. Cape Town, Johannesburg, Tshwane, East Rand, Nelson Mandela Bay; local councils incl. Emfuleni, Mogale City, Stellenbosch) | **R33.27/hour from 1 March 2026** | Confirmed by several sources (Gazette 54075, 3 Feb 2026, GN R.7083) |
| Area B (KwaZulu-Natal) | Set by the BCCCI collective agreement, not the sectoral determination | Confirmed |
| Area C (rest of SA) | **R30.33** per CMS and doc 2; **R30.00** per SERR | **Conflict: read the Gazette** |
| RBC main agreement (contract cleaning, excluding KZN) | R33.27/hour until 28 Feb 2027; pays the national minimum if that becomes higher; annual bonus of one week's wage × 4.33 | Seen on acts.co.za |
| Wage is set by place of work | Doc 2 §4.2, citing acts.co.za | Plausible, not checked |
| RBC scope varied from 3 Nov 2026 to eight provinces excluding KZN | Doc 2 §4 | **Not checked** |
| Provident fund, council levies | Mentioned in Gazette notices; amounts not checked | **Not checked** |

Design consequence: none of these numbers go in code. They are rows in the shared wage-rule table (`CLEANING-03` §4) with effective dates, a source document and two-person approval (REG-001 to REG-005). The next annual change is due 1 March 2027 (the RBC rate ends 28 Feb 2027).

### 1.2 Cost structure
Costing is built **per post**, then converted to people.

```
For each post p, each month m of the contract:
  hours(p,m)      = ordinary + overtime + Sunday + public-holiday + night hours from the post's schedule and the calendar
  rate(p,m)       = wage rule for (site area, worker category, effective on m)  ≥ floor  (CST-002)
  direct(p,m)     = Σ hours by class × rate × class multiplier (from rule: e.g. overtime 1.5, Sunday 2.0, PH 2.0)
  cover(p,m)      = direct(p,m) × (cover factor − 1)        leave, sick and absence cover; factor ≥ 1.0 (CST-008)
  provisions(p,m) = (direct + cover) × (bonus% + provident% + levy%)   from the applicable agreement (CST-009)
  statutory(p,m)  = (direct + cover + bonus) × (UIF employer % + SDL % + COIDA %)

Labour L      = Σ direct + cover + provisions + statutory
Supervision   = supervisor and site manager posts, costed the same way or at contracted salaries
Materials C   = consumables + chemicals (only those the contract makes the contractor responsible for)
Equipment E   = machine depreciation or hire + servicing + PPE + uniforms
Transport T   = staff transport (night shifts), supervisor travel, deliveries
Overhead O    = allocation rule (% of labour, or fixed per site)
Risk R        = contingency % (site-specific)
Working cap W ★ = cost of funding wages until the client pays (debtor days × cost of money); important on government work

Total cost    = L + Supervision + C + E + T + O + R + W
Sell price    = Total cost ÷ (1 − target margin)       never Total × (1 + markup) unless the user picks markup mode, labelled
```

★ = not in either blueprint.

### 1.3 Worked example (illustrative only)
Office building, Area A, 20 cleaner posts, 45 hours/week weekdays, 2 supervisors. Assumed: cover factor 1.10; bonus per RBC clause (one week × 4.33 per year = 8.33% of wages); UIF, SDL and COIDA at 1% each as placeholders; supervisors R12,000 each; provident fund and levies left out because the amounts were not confirmed.

| Line | Amount (R/month) |
|---|---|
| Direct wages: 20 posts × R33.27 × 45 h × 4.333 weeks | 129,743 |
| Cover (factor 1.10) | 12,974 |
| Bonus provision (8.33%) | 11,885 |
| UIF + SDL + COIDA (3 × 1%, placeholders) | 4,638 |
| Supervisors (2) | 24,000 |
| Chemicals and consumables | 15,000 |
| Equipment and PPE | 8,000 |
| Transport | 6,000 |
| Overhead | 12,000 |
| **Total cost** | **224,240** |
| Sell price at 20% margin (÷ 0.80) | **280,300** |
| Sell price at 15% margin | 263,812 |

What the blueprints' method would miss on this job: cover and bonus together are **R24,859 a month** (direct wages R129,743 vs R154,602 with cover and bonus). On a 3-year contract that is about R895,000 the contractor carries without having priced it.

(Computed with Python in this session; figures rounded to the rand.)

### 1.4 Inputs, scenarios and outputs
- **Inputs:** sites and posts (from the site survey), service frequencies, floor areas by type, wage rule (auto from site area), cover factor (tenant default, override with reason), allowances, materials list from Catalogue with prices, equipment list, transport model, overhead rule, risk %, payment terms, contract length, escalation assumption.
- **Scenarios:** up to 5 per costing (e.g. 18 vs 20 posts; 15% vs 20% margin; with and without night shift). Side-by-side comparison.
- **Escalation:** each contract year uses the rule in force or, for future years, an assumed increase % (flagged as assumption).
- **Outputs:** monthly and annual cost and price, cost per post, per hour, per m², margin and markup both shown, sensitivity (±5% wage, ±10% consumables), break-even margin.
- **Priced schedule for buyers:** sell rates per line only (TEN-002). Optional SBD-style labour cost breakdown showing wage, hours and statutory lines (often required by government tenders) without overhead or profit.

### 1.5 Approval matrix

| Condition | Action |
|---|---|
| Margin ≥ target | Normal approval (any `CLEANING_COSTING_APPROVE` other than preparer) |
| Minimum ≤ margin < target | Manager approval |
| Margin < minimum | Director approval with written reason |
| Any rate below floor | Blocked, no override |
| Draft (unapproved) rule version used | Blocked for final approval |
| Unpriced scope line | Blocked for final quote |
| Contract > 12 months without escalation | Warning |
| Material price > 30% above catalogue price | Procurement review |

On approval: snapshot frozen (CST-006); re-running gives the same answer (CST-013).

### 1.6 After award: baseline vs actual
The approved costing becomes the contract baseline. Each month, profitability compares baseline per site to: actual approved hours × actual rates (from timesheets), relief and overtime, consumables issued, equipment cost allocated, revenue invoiced. Variance shown by line. Alert when a site's monthly margin falls more than N points below baseline (tenant setting, default 5).

### 1.7 Job pricing (once-off and domestic)
Simpler: rate card per service (per hour, per room, per m², fixed package), extras, call-out and travel fee, minimum charge. Uses Invoicing quotes; acceptance books the job. Still checks that the labour hours priced at the paid rate do not fall below the wage floor (warning for jobs, block for contracts).

---

## Part 2: HandyFlow subscription pricing

### 2.1 Problems with the blueprint pricing
- Overage packs undercut the tiers: Starter R499 + 4 × R149 = **R1,095 for 50 staff** vs Growth R1,499 (`CLEANING-01` E1).
- Per-employee price falls from ~R50 (Starter) to ~R15 (overage), inviting customers to stay on Starter.
- Meters for contracts and jobs charge for records, which doc 2 itself says to avoid.
- Flat tiers clash with the model now proposed for HR (R299 + R35/employee), Security (R790 + R39/guard) and Earthmoving (base + per machine).

### 2.2 Proposal: base + per active worker
**Active worker** = anyone rostered, clocked in or assigned a job in the billing month. Seasonal, event and relief staff cost nothing in months they do not work, which answers doc 1's "don't penalise temporary workers". Field app use is included (no separate mobile-user meter).

| | **Starter** | **Growth** | **Business** | **Enterprise** |
|---|---|---|---|---|
| Who | Domestic and micro firms | Office and retail contractors | Tender contractors, industrial, multi-branch | National providers, groups |
| Price (excl. VAT) | **R399/month incl. 10 active workers, R35 each above, max 20** | **R890 + R25 per active worker** | **R2,490 + R30 per active worker** | **From R12,000/month, annual, negotiated per worker** |
| Example | 15 workers: R574 | 50 workers: R2,140 | 150 workers: R6,990 | — |
| Active sites (soft cap) | 5 | 25 | 100 | Negotiated |
| Jobs, booking, checklists with photos, customer sign-off, job invoicing | ✓ | ✓ | ✓ | ✓ |
| Sites, zones, cleaning plans, field app, supervisor register, basic roster | ✓ | ✓ | ✓ | ✓ |
| Attendance and timesheets to HR payroll | ✓ | ✓ | ✓ | ✓ |
| Incident reporting | ✓ | ✓ | ✓ | ✓ |
| Contracts, posts, recurring billing, roster validation, relief, inspections, complaints, client monthly report | — | ✓ | ✓ | ✓ |
| Client portal | — | Basic | ✓ | ✓ + client regions |
| Contract costing engine, scenarios, tender attach, mobilisation, SLA engine, profitability vs baseline | — | — | ✓ | ✓ |
| Consumables, chemicals/SDS, equipment, risk assessments, safety files | — | Consumables only | ✓ | ✓ |
| Regions, branch-scoped managers, approvals designer | — | — | ✓ | ✓ |
| Multi-entity, API and webhooks, SSO, subcontractor portal, data export feeds, SLA | — | — | — | ✓ |

Checks: Starter is capped, so it cannot undercut Growth; Business costs more than Growth at every size, so the step up is chosen for features, not price.

**Bundle:** a cleaning firm also needs HR and payroll (HR proposal R299 + R35/employee). At 50 staff that is ~R2,049 + R2,140 = ~R4,189/month. Proposed bundle: 20% off HR when Cleaning Growth or above is active. Check against the platform's multi-module discount rules.

**Add-ons:** biometric clocking connector (per device), SMS/WhatsApp message packs (pass-through cost), extra legal entity, AI assistant (usage-based), extra storage (R49 per 10 GB).

**Never tiered:** wage-floor check on costings, attendance basics, incident reporting, audit trail, export of own data, tenant isolation, POPIA controls.

**Pilot:** 30 days for qualified firms with assisted import (staff from HR import, sites and posts from CSV).

### 2.3 Implementation in the platform
- Catalogue row `cleaning` in `module_catalogue`; tiers and per-unit prices in the tier book (`module_tiers`, `module_tier_prices`, `tenant_module_subscriptions`, V638).
- `cleaning.EntitlementRules` (Catalogue pattern): feature flags by tier (`cleaning.contracts`, `cleaning.costing`, `cleaning.portal`, `cleaning.inventory`, `cleaning.safety_advanced`, `cleaning.regions`, `cleaning.api`).
- Meters: `ACTIVE_WORKERS` (monthly distinct), `ACTIVE_SITES`. Soft caps warn at 80/90/100%; block only **creating** new sites over the cap, never rostering, clocking, reporting or billing existing ones (Earthmoving rule).
- Downgrade: nothing deleted; records over the new limits become read-only; features above the tier hide but their history stays viewable.

### 2.4 To do before launch
- Research SA cleaning-software rivals and prices (not done here).
- Test prices with 5–10 cleaning firms of different sizes.
- Infrastructure cost per active worker (photos are the main storage driver).
