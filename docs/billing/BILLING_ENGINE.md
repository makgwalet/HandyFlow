# The billing engine

What HandyFlow charges a company, from price to payment. Code: `platform/.../billing/invoicing`. Tables: `V1524__billing_engine.sql`.
It replaces `AdminInvoiceService`. The staff portal addresses did not change.

## Switches (both off)

| Setting | Off (now) | On |
|---|---|---|
| `BILLING_AUTO_SEND` | Every invoice is a draft. Staff check it and press Send | Invoices are sent as soon as they are made |
| `BILLING_OVERDUE_ENFORCE` | The daily job lists who is overdue in the platform inbox and changes nothing | A company with an overdue invoice moves to PAST_DUE |
| `BILLING_DUE_DAYS` | 30 | Days to pay, counted from the day of sending |
| `BILLING_PRICE_NOTICE_DAYS` | 60 | Least number of days between a price notice and the new price (30 to 365) |

## Before the first run

1. Run `PRE_DEPLOY_REPORTS.sql`.
2. **Check the seller details on the invoice.** The bank account, VAT number and registration number in `PlatformInvoiceModel` and `EmailTemplates` look like placeholders.
3. Approve the prices you want. V1524 adds the platform tier, extra-seat and extra-worker prices as **proposals**; an unapproved price is never charged. A company with no platform tier is charged only for its modules at catalogue price.

## The rules

- **Lines:** platform tier; each module at its agreed tier price, or at the catalogue price; extra units of a module and extra active workers of the months before; extra seats; one-off lines for days and upgrades not charged yet. Trials are listed at R0.
- **Offered or not:** a sold module that is offered has a price above R0 or a recorded reason why it is free (`free_reason`, V1545). A module that is not offered can't be added; whoever has it keeps it and is charged as before.
- **Rounding:** each line to cents, half up. VAT once, on the invoice total, from `VatRateProvider`; the rate is stored on the invoice.
- **Agreed prices** stay as agreed (`tenant_module_subscriptions.price_snapshot`). Without a tier a company pays the catalogue price, or the lower one it kept: see *Price holds*.
- **Discount:** per module, the highest of a code, a partner agreement and the volume ladder. Never two. The ladder (`admin_volume_discounts`) is read each time and counts modules that are paid for. The platform tier, seats, extra units and workers are never discounted.
- **Seats:** active people above the included number (`usage_limits`, SEATS), without field workers and without whoever has a paid seat in a module: see *Counting usage*. An invitation does not count.
- **Workers:** last month's reading, `PUT /api/v1/admin/tenants/{slug}/active-workers`. Without one, the people without a web sign-in who used an app on at least one day of the month (`worker_activity_days`, see `docs/iam/FIELD_WORKERS.md`). Nobody counted, nothing charged.
- **Days:** the day of the change counts. 12 of 31 days left means 12/31 of the price.
- **Not charged:** the free core, access kept from an old plan (LEGACY), a company in its trial, suspended or cancelled, and a module that staff switched on by hand, until the next month.

## Price holds (V1546)

- **A dearer catalogue price is for new customers.** A trigger on `module_catalogue` gives every company that pays for the module a line in `module_price_holds` with its old price and no end date, however the price was changed.
- **A lower price is for everyone at once.** What a company pays is the lower of the two, worked out in one place: `hf_module_price(company, module, day)`.
- **Ending it:** staff portal, Modules, *Companies that keep an old price*. Choose the 1st of a month, at least 60 days away, read the letter, send. Needs the right to approve prices. Each company's end date is stored only when the mail server took its notice; the database refuses an end without one. A refused address is named, nothing changes there, and trying again writes to that company only.
- **The notice is a promise.** If the price rises again after it, the company still pays what the notice said, and that price is held in turn.
- **Taking it back** is possible until the day itself. The companies are told.
- **Not held:** trials (they pay nothing yet and see the price before they choose), and a company that gives a module up and takes it again after its access ended.
- **Not covered:** the platform plan, extra seats and extra workers follow their approved price at once. None is approved today. Tier prices were always kept as agreed; there is no notice for those yet.
- The mail server taking the message does not prove that somebody read it. The text, address and time are kept in `module_price_holds`, and the company sees the change in Billing and its history.

## Counting usage (V1547)

- **What is counted** is decided by each module: ten classes `*UsageMeter`, one in each module, with one query (`shared.UsageMeter`). Billing never reads a module's tables. `UsageMeterCoverageTest` fails when a module priced by the unit has no meter.
- **When:** just after midnight on the 1st, for the month that ended. The count is kept in `billing_meter_readings` with the tier, included number and unit price of that moment, and with the IDs of what was counted.
- **What is charged:** the units above the included number, on the next monthly invoice, as a line of their own (`UNITS`) without discount. A module that started on the 15th pays its extra units for the days from the 15th. The unit price is always per month, also for a tier that is paid yearly: enter it so in the price list.
- **For information only** (`charge = FALSE`): trials, modules without a tier, and companies that do not pay. Until a tier price is approved that is everybody.
- **A missing number is not zero.** The company gets no invoice (`USAGE_MISSING`), stands in the run summary, and is named in the platform inbox every Monday after the 5th. Staff portal, Invoices, *Usage counted*: enter the number by hand; who did it and what it was before is in the staff audit log.
- **On an invoice the number is fixed**; the database refuses a change. Void the invoice, correct, make it again.
- **A module that was given up** still pays the extra units of its last month. A company that was suspended or cancelled gets no invoice by itself; the numbers stay open and go on its next monthly invoice if it comes back.
- **Seats:** `PlatformSeats` is the only count of platform seats, used by the invoice, the Usage screen, the preview of a change and the limit on invitations. Somebody with a seat in Internal Audit, Audit Firm, Collections Agency or Recruitment Agency is left out, once, as long as the company pays a tier for that module. Never more people than the tier pays for. The rules: `docs/commercial/HANDYFLOW_PLATFORM_SEAT_CREDIT_RULES.md`.
- **The company sees it** under Billing, Usage, with the cost and a cheaper tier when there is one, and gets one email at 80, 90 and 100% each month. Billing blocks nothing at a limit and never changes a tier.
- **Beside this:** Internal Audit and Bookkeeping have limits of their own that a company can switch to ENFORCE (`audit_entitlement_settings`). They are off unless switched on, and Internal Audit's counts everybody with a right there, not the auditors that are charged.

## Jobs (all leased, all safe to repeat)

| When | What |
|---|---|
| 00:05 daily | Starts scheduled changes: closes the record and moves the usage tier |
| 02:15 daily | Overdue: report, or PAST_DUE when switched on |
| 02:30 daily | (existing) Suspends 7 days after the due date passed. It counted from the last edit of the row before (M8) |
| 00:05 to 05:50 on the 1st, every quarter of an hour | Counts last month's usage. The later runs pick up what failed |
| 07:20 daily | Emails companies that reach 80, 90 or 100% of a module's included number |
| 06:30 on Mondays from the 6th | Names companies without an invoice because a number is missing |
| 06:00, 1st to 5th | The month's invoices. Counts first what is still missing. The later days pick up what failed. Summary in the platform inbox |

Each invoice is its own transaction and first locks the company's subscription row. `ux_billing_invoices_month` makes a second invoice for the same month impossible, whatever runs twice.
Work is signed by the row `billing-scheduler@handyflow.co.za` in `admin_users`, which cannot sign in (C5).

## Paying

`mark-paid` pays the balance; `payments` records part of it, once per `Idempotency-Key`. When no overdue invoice is left the company is ACTIVE again, also from SUSPENDED (H6). A company that staff suspended stays suspended.
With another overdue invoice left, the days count from that one. Invoices copied from the old table are reported and never start the process.

A credit note belongs to an invoice and needs a second person. If only one person can approve money, that person may, and the note is marked `self_approved`.
An invoice without a payment can be voided; what it charged is owed again and goes onto the next one.

## Changes by the company

`POST /billing/changes/preview` makes the change in a transaction, reads the figures and rolls back. `POST /billing/changes` takes the `quoteId`, does the same work and commits. If its figures differ from the preview it is refused (`QUOTE_CHANGED`). So the amount shown is the amount charged. A quote is valid for 30 minutes; the same quote twice gives the first answer.

| Kind | Starts | Money |
|---|---|---|
| ADD_MODULE | now | a trial if it never had one, otherwise the days left |
| CHANGE_TIER, CHANGE_PLAN up | now | the difference for the days left |
| CHANGE_TIER, CHANGE_PLAN down, REMOVE_MODULE | when the paid period ends | no refund |
| CHANGE_PERIOD (monthly, yearly) | when the paid period ends | the new price then |

`DELETE /billing/changes/{id}` undoes one that has not started. `GET /billing/overview`, `/billing/invoices` and `/billing/invoices/{id}/pdf` are for the Billing page.

## Monthly revenue

The view `billing_monthly_revenue` is the only definition: lines of this month's invoices after discount, before VAT, a yearly price as a twelfth. It is R0 until the first run of a month.

## Not built

Extra legal entities. (Card payments, retries and refunds: `docs/payments/PAYMENTS.md`.) The old `plans` (R599, R1,299, R2,999) are not charged; `/billing/subscription/change-plan` still exists and has no effect on an invoice.

## How this was tested where it was written

There was no Maven and no Docker there. The real classes of `billing/invoicing`, `ModuleTierService`, `AdminDiscountService`, `ModuleService` and `SubscriptionService` were compiled with small stand-ins for Spring and JPA, and the methods of
`BillingEngineIntegrationTest` ran unchanged against PostgreSQL 16 with V1524 applied, with the server in UTC and in South African time. Run them properly with `mvn -Dtest='Billing*,Invoice*,ModuleT*,TierPricing*,AdminInvoice*' test`.
