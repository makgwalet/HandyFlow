# Platform seats and module seats: nobody is charged twice

31 December 2026. **Status: PROPOSAL.** Nothing is built.

## 1. The problem

The platform plan charges for people, and so do seat-priced modules. For an audit firm of 15 practitioners on the Auditor Practice Business tier:

| | Amount |
|---|---|
| Module, 15 seats included | R5,490 |
| Platform Starter: 5 seats included, 10 extra at R129 | R1,290 |
| **Together** | **R6,780** |

The platform part is not "15 x R86": the first five people are free and the other ten cost R129 each. On the Growth plan (R1,299, 20 seats) the total is R6,789.

## 2. What the code does today

- **There is no exemption for anybody.** The rule that guards add nothing exists only as text in the platform audit of 26 December. Security has no price per guard in the price book.
- Guards are not platform seats anyway: field workers (`member_type = 'WORKER'`) are left out of the seat count and counted as active workers. For Guard the number is still entered by hand.
- Client contacts, outside auditors and candidates are in separate tables and were never counted.
- The seat count is written in several places (`BillingStateReader.seats`, `UsageService` twice, `ChangeService`). They already differ: usage includes open invitations, billing does not, and the change preview (`ChangeService.impact`) also counts field workers, so it shows too many people.
- All platform seat prices are unapproved, so no company pays for a seat today. **Now is the time to change this.**

## 3. The rule

**Approved on 31 December 2026 and built (V1547, `PlatformSeats`).** One thing differs from this text: nobody has to be *named*. Who holds a seat follows from the work, so that no second list has to be kept:

| Module | Holds a seat |
|---|---|
| Internal Audit | On the team of an audit in Fieldwork or Reporting on the last day of the month |
| Audit Firm | An active member of the firm, except a read-only inspector |
| Collections Agency | An active collector; one that is linked to no user is charged by the module but cannot be left out of the platform seats |
| Recruitment Agency | Added or moved an application, placement or interview, or wrote to a client or candidate, during the month |

> An active person who holds a named seat in a module that charges per seat, and that the company pays for, is not counted as a platform seat.

| Case | Result |
|---|---|
| Named seats in two paid modules | Left out of platform seats once. Each module charges its own seat |
| Module in trial, or not paid for | Counts as a platform seat |
| Has the rights but no named seat (an owner) | Counts as a platform seat |
| Seat ended during the month | Judged at month-end, like every count |
| Modules that don't charge per seat (Accountant, Payroll Bureau, Booking Agency, Debt Collection, External Audit, Legal / Compliance) | Their staff stay platform seats |
| Field worker whose module charges per person (Security, once priced) | Left out of active workers, same rule |
| Fewer people than the module includes | Only people who really hold a seat are left out. Unused seats give no credit |

**Seat-priced modules now:** Internal Audit, Auditor Practice, Collections Agency, Recruitment Agency.

**A module seat gives no extra rights.** What a person may do still comes only from their role. This rule changes the bill and nothing else.

## 4. Can it be misused?

A company could name everybody as an auditor to avoid platform seats. That costs more, not less: the cheapest extra module seat is R240 a month (Collections Agency, Business) and the dearest platform seat is R129. **Keep it so:** a build check should refuse a module seat price at or below the platform seat price.

Included seats are the exception. A firm with free places in its tier could name office staff there. Those places are paid for, so this is acceptable.

## 5. How it was planned

Built as `shared.UsageMeter` (with `seats()`) and `shared.SeatCount`; `docs/billing/BILLING_ENGINE.md` says how it works now. History: each month's reading keeps the user IDs, the tier and the price, and the invoice says how many people are left out and by which module. A change during a month is in the module's own history (team of an audit, members of the firm, collectors) and in the billing history.

No new table of seat entitlements. It would repeat what the modules and `tenant_module_subscriptions` already hold, and the two could disagree (common rule 1).

1. `shared.SeatHolders`: a seat-priced module returns the user IDs with a named seat for a company and a date.
2. One class, `PlatformSeats`, does the only count: active people, less those who hold a seat in a paid seat-priced module. Billing, the usage screen and the change preview all use it.
3. The month's result is kept in `billing_meter_readings` with the number left out per module, so an invoice can be explained later.
4. The invoice says it: "Extra seats: 7 in use, 5 included (15 people are covered by Auditor Practice)".

**Still to do:** link every collector to a user when there is one; the build check on seat prices of section 4.

## 6. Examples (Starter plan, 5 seats included, extra seat R129)

| Company | Before | After |
|---|---|---|
| Audit firm, 15 practitioners | R1,290 | R0 |
| Audit firm, 15 practitioners and 7 office staff | Growth plan with 2 extra seats: R1,417 (staying on Starter would be 17 x R129 = R2,193) | 2 extra: R258 |
| Accountant, 8 staff | R387 | R387: not a seat-priced module |
| Recruiter who is also a collector, both paid | Platform seat and two module seats | Two module seats |

## 7. Tests

Every row in section 3; a person in another company with the same email; the owner with all rights; the same number in the bill, the usage screen and the preview.

## 8. Decision for the owner

Approved on 31 December 2026. Without the rule the prices of the four seat-priced modules would have to come down, because their customers would pay twice.
