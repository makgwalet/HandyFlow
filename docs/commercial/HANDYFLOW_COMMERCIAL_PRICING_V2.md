# HandyFlow commercial pricing, version 2

**Status: PILOT PRICES, accepted for testing by the owner on 31 December 2026.** V1545 records them in the price book as proposals, from 1 January 2027. None is approved, so nobody can choose or be charged one. A price is live only after an administrator approves it.
**The ten modules are hidden (V1545):** nobody can add them; companies that have one keep it.
Covers the ten modules that are sold at R0 today. Per month, in rand, excluding VAT.

## 1. Prices

"+R" is the price of one more unit above the included number. Tier names for Internal Audit are the ones already in the price book.

| Module | Unit | Tier 1 | Tier 2 | Tier 3 | Tier 4 | From |
|---|---|---|---|---|---|---|
| Internal Audit | Auditor seat | Solo R999, 2, +R480 | Team R2,299, 5, +R390 | Professional R4,999, 15, +R320 | Business R8,999, 30 | Enterprise, negotiated |
| External Audit | Audits in 12 months | Entry R490, 1 | Growth R1,490, 3 | Business R3,490, 10 | | Enterprise R5,500, negotiated |
| Accountant | Active client | Entry R499, 20, +R20 | Growth R1,190, 75, +R14 | Business R2,990, 300, +R10 | | Enterprise R7,900, 800 |
| Auditor Practice | Practitioner seat | Entry R990, 2, +R480 | Growth R2,290, 5, +R390 | Business R5,490, 15, +R320 | | Enterprise R11,900, 40 |
| Booking Agency | Active client business | Entry R590, 10, +R55 | Growth R1,490, 30, +R49 | Business R3,990, 100, +R39 | | Enterprise R9,900, 300 |
| Collections Agency | Collector seat | Entry R890, 2, +R390 | Growth R2,490, 8, +R290 | Business R5,990, 25, +R240 | | Enterprise R13,900, 60 |
| Debt Collection | Managed case | Entry R299, 25, +R9 | Growth R790, 150, +R4 | Business R1,990, 750, +R2 | | Enterprise R5,500, 3,000 |
| Legal / Compliance | Legal entity | Entry R299, 1, +R349 | Growth R990, 3, +R290 | Business R2,990, 10, +R240 | | Enterprise R7,500, 30 |
| Payroll Bureau | Employee paid in the month | Entry R490, 30, +R15 | Growth R1,490, 120, +R12 | Business R4,490, 500, +R9 | | Enterprise R11,900, 1,500 |
| Recruitment Agency | Recruiter seat | Entry R490, 1, +R390 | Growth R1,690, 5, +R340 | Business R4,490, 15, +R290 | | Enterprise R10,900, 40 |

New in this version: Legal / Compliance Entry gets an extra price (+R349), and Booking Agency Enterprise an included number (300).
The price of an extra unit at Enterprise is agreed per contract and written into the company's own agreed price.

## 2. When moving up is cheaper

The first whole number of units at which the next tier costs less. The rule: it must not be higher than what the next tier includes, otherwise nobody has a reason to move.

| Module | Tier 1 to 2 | Tier 2 to 3 | Tier 3 to 4 or Enterprise |
|---|---|---|---|
| Internal Audit | 5 (includes 5) | 12 (15) | 28 (30) |
| Accountant | 55 (75) | 204 (300) | 792 (800) |
| Auditor Practice | 5 (5) | 14 (15) | 36 (40) |
| Booking Agency | 27 (30) | 82 (100) | 252 (300) |
| Collections Agency | 7 (8) | 21 (25) | 58 (60) |
| Debt Collection | 80 (150) | 451 (750) | 2,506 (3,000) |
| Legal / Compliance | 3 (3) | 10 (10) | 29 (30) |
| Payroll Bureau | 97 (120) | 371 (500) | 1,324 (1,500) |
| Recruitment Agency | 5 (5) | 14 (15) | 38 (40) |

External Audit has no extra price: a company that needs one more audit moves up a tier.

## 3. What counts as one unit

| Module | Counts | Does not count |
|---|---|---|
| Internal Audit | A person on the team of an audit that is in Fieldwork or Reporting on the last day of the month | The owner or an administrator who only has the rights; people who answer findings; committee members |
| External Audit | An engagement, on the day it is started, for one financial period. 12 months back from the invoice | Planned engagements; reopening one for corrections; outside auditors |
| Accountant | A client whose stage is Active, Onboarding or Offboarding on the last day of the month | Paused and closed clients, archived clients |
| Auditor Practice | An active firm member | Read-only inspectors; client contacts |
| Booking Agency | A client business that is active on the last day of the month | Inactive ones; the people who book |
| Collections Agency | An active collector | Creditor clients, debtors, portal users |
| Debt Collection | A case that was open on the last day of the month | Settled, written off and closed cases. Disputed and handed-over cases do count: they are still managed |
| Legal / Compliance | A legal entity with status Active | Dormant, dissolved and sold ones |
| Payroll Bureau | A different employee with a payslip in a run that was finalised in the month, once however often paid | Reversed runs, employees not paid |
| Recruitment Agency | A person who worked on an application, placement, interview, client or candidate during the month | The owner or an administrator who only has the rights; candidates; client contacts |

## 4. Rules for every module

1. The base price is charged in advance, extra units one month later, when the month is over and counted.
2. Extra units are never discounted by the volume ladder, a code or a partner agreement, the same as platform seats and workers today. *(Decision 4)*
3. Counted once, at month-end. A short peak costs nothing. Exceptions: payroll counts everyone paid in the month, External Audit counts starts.
4. Warnings at 80%, 90% and 100%, with the cheaper tier shown. HandyFlow never changes a tier by itself.
5. Reaching the included number locks nothing. No record becomes unreadable.
6. During a trial nothing is charged and no seat is covered.
7. Security, audit history, privacy tools and legal safeguards are in every tier.
8. A person whose seat is paid for in a module is not charged as a platform seat too: `HANDYFLOW_PLATFORM_SEAT_CREDIT_RULES.md`.

## 5. External Audit and the 12-month question

A company could subscribe for one month, run its audit and stop. Two ways to handle it:

| | How | For and against |
|---|---|---|
| A. 12-month commitment | The customer signs for a year | Closes the gap. **Cannot be used yet**: decision D-24 says annual terms need legal review first (automatic renewal, early ending, Consumer Protection Act) |
| B. Count 12 months back | Audits started in the last 12 months count, also after leaving and coming back | Works without new terms. A customer can still leave after a month, but then the workspace becomes read-only during the audit |

Recommendation: start with B and ask the lawyer about A with the other D-24 questions.

## 6. Yearly payment

Two months free (pay 10, get 12) is in the price book for the platform plans as an **unapproved proposal**. It is not an existing offer, and D-24 applies to it as well.

## 7. Names

"External Audit" is for the company being audited; "Auditor Practice" is for audit firms. Two careful readings have mixed them up. Proposal: show them as **Audit Readiness** and **Audit Firm**. Only the displayed names change; the module keys stay.

## 8. What the prices rest on

- Internal Audit, External Audit and Booking Agency start from their module audits. The rest are proposals from public competitor prices, which rarely offer the same thing.
- Margin is unknown: there are no figures for hosting, storage, support or messages per customer.
- Test with three to five pilot customers per module before approving.

## 9. Decisions for the owner

| # | Decision | Answer, 31 December 2026 | Built |
|---|---|---|---|
| 1 | Hide all ten until they have an approved price | Yes. Selling only: access, trials, records and invoices stay | V1545 |
| 2 | Accept the prices in section 1 as proposals to test | Yes, as pilot prices. No change for existing customers without an approved plan and notice | Recorded, not approved |
| 3 | Audit Readiness: A or B | **Open.** Recommendation: B | |
| 4 | Discounts on extra units | None. The invoice shows them apart from the discounted base | Built (V1547) |
| 5 | The two new names | Yes: Audit Readiness, Audit Firm. Keys stay | V1545 |
| 6 | Module-paid seat not charged again | Yes, as one central rule with a history | Built (V1547) |
| 7 | Is Zeta Earthmoving a test company, and the three trials tests? | Zeta Earthmoving: yes, a test company. The three trials: **open** | |
| 8 | Existing customers keep their module price until a date with written notice | Yes | V1546 |

## 10. Agreed free modules

A sold module that is offered needs a price, or a line here **and** the same reason in `module_catalogue.free_reason`, set by a migration. The database refuses anything else (`ck_module_price_or_reason`), so a migration that forgets it fails in every build that runs the migrations.

| Module | Reason | Agreed |
|---|---|---|
| None | | |

## 11. Offering a module again

1. Propose a price and have someone else approve it. The tier prices alone are not enough: a customer who adds a module without a tier pays the catalogue price.
2. Admin portal, Modules, **Offer**. It is refused while the price is R0.

Companies that already pay for the module, or have it for R0, keep that price until you end it with a written notice (V1546, `docs/billing/BILLING_ENGINE.md`, *Price holds*).
