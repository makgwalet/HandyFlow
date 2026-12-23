# Insurance Brokerage: clients, insurers and the policy lifecycle

## 1. Clients (`InsBrokClient`, `InsBrokClientService`)

- Type `INDIVIDUAL` or `COMMERCIAL`; name; contact fields; a **default commission rate** (0 to 100) used when a policy has no rate of its own; an **adviser** (a user of the company); optionally one **branch**; active or deactivated (a deactivated client cannot get new quotes).
- A client you add is given to you as adviser; existing clients have none until an admin sets one (admin only, recorded in the history).
- Editing a client records **field names only** in the history.
- **Stage and segments** (company-named, nothing pre-filled, retiring a name stops offering it but clients keep it) are managed in "Stages and segments" (admin) and set by managers per client.
- **People around a client**: contact, director, shareholder, beneficial owner, trustee, partner, authorised representative, spouse or partner, dependant, other. No identity numbers. **Groups** (family, company group, other) link the clients themselves with a role each (principal, member, holding company, subsidiary).
- **Contact notes**: date, channel (call, e-mail, WhatsApp, SMS, meeting, other), short note, optional follow-up date; typed by staff; never edited, only the follow-up can be marked done; the history records the channel only.
- **Find a client** (`InsBrokClientOverviewService`): one read-only page of the latest policies, quote requests, claims, complaints and fees already recorded, within the person's adviser and branch limits.

## 2. Insurers and products

- **Insurers** are master data (name, contact, active flag); an insurer has no commission rate of its own here (that lives in agreements, policy and client).
- **Products** (`InsBrokProductService`): a name, a type of cover and a note per insurer; nothing is priced, no eligibility rule is kept; a product is **switched off, never deleted**, so quotes that name it stay readable.

## 3. Quotes (`InsBrokQuoteService`, V1393)

1. **Quote request** for a client: type of cover and what is to be insured.
2. **Quotes** returned by insurers are **typed by staff**: premium, frequency, excess, sum insured, date received, valid-until date and notes on limits, exclusions, conditions, benefits. No insurer integration, no system price.
3. Steps only go forward: `REQUESTED → SUBMITTED → RECEIVED → PRESENTED → ACCEPTED`, with `DECLINED` (reason) and `EXPIRED` possible from any open step. Quotes can be added or edited only while the request is submitted or received.
4. **Comparison**: side by side; the lowest premium is marked **only among quotes with the same payment frequency**, with a caption that a lower premium is not automatically better; display only. "Save this comparison" keeps a **frozen, numbered copy**; moving to Presented keeps one automatically and marks it as shown to the client.
5. **Accept** creates a policy in `QUOTE` status from the accepted quote (the quote must belong to the request and still be valid). Nothing is bound, activated, invoiced or posted.
6. Notes refuse 13-digit runs; history records that something happened, never figures or notes.

## 4. The policy (`InsBrokPolicy`, `InsBrokPolicyService`)

One row per policy **term**. A renewal creates a **new row**, chained by `renewal_of_policy_id`; the old row is never changed except to become `RENEWED`.

```
New business:  QUOTE ─bind→ BOUND ─activate→ ACTIVE
Renewal:       renew() on an ACTIVE or LAPSED row creates a NEW row directly in ACTIVE
From ACTIVE:   lapse → LAPSED ─reinstate→ ACTIVE
Terminal:      cancel (with reason) from QUOTE / BOUND / ACTIVE / LAPSED → CANCELLED
               expiry sweep (the day after the end date, no renewal) → EXPIRED
               RENEWED is set on the old row when renew() creates the new term
```

### Fields
Insurer, policy number (the brokerage's own tenant-wide reference from `InsBrokNumberGenerator`; the insurer's number is captured at bind), quote reference, **line of business** `MOTOR, PROPERTY, HOME, EQUIPMENT, COMMERCIAL_ASSET, LIABILITY, OTHER`, asset type and reference, sum insured, premium, **frequency** `MONTHLY, QUARTERLY, ANNUAL`, excess, **commission rate** (optional), start and expiry dates, status, bound/activated/cancelled dates, cancel reason, notes.

### Server checks (`InsBrokRules`, BRK-07, BRK-08)
Client and insurer must belong to this company and be active; cover type, frequency and client type from the lists; money not negative; commission 0 to 100; expiry after start; stored values that break these checks are refused on the next edit until corrected.

### What happens on each move

| Move | Effects |
| --- | --- |
| `bind` | Captures the insurer's policy number; state BOUND |
| `activate` / `renew` | State ACTIVE; **expected commission** recorded for the term (premium × rate); **client commission invoice** raised and posted unless turned off or premium is zero (see `IB_06`); history entry. A zero-premium policy activates with "no invoice" in its history |
| `lapse` | LAPSED; expected commission kept and shown as at risk; invoice untouched |
| `reinstate` | LAPSED → ACTIVE; the invoice hook runs only from activate and renew, so no new invoice is raised; it does **not** undo a credit note |
| `cancel` | CANCELLED with a reason; expected commission marked **VOID**; the invoice is **flagged for review** ("invoices to review"); **if the company's "credit on cancel" setting is on**, a credit note is raised for the whole open balance of each sent or part-paid invoice of that policy in the same transaction (any failure rolls back the cancel); otherwise staff issue a credit note themselves |
| Expiry sweep | Marks EXPIRED the day after the end date when no renewal exists (even if a renewal is in progress; owner choice) |
| `update` | Allowed in any non-terminal state, **including after activation**; the old and new premium/rate and other values are recorded in the history; the invoice already raised is **not** changed |

### Renewal chain
`GET /policies/{id}/renewal-chain` returns every term oldest first, guarded against loops (maximum 50).

## 5. Renewals work list (`InsBrokRenewalService`, V1385)

Active policies expiring within the company's **look-ahead** (default 90 days, 14 to 365, admin setting) plus policies that **expired in the last 60 days** with no outcome. Groups: overdue, due within a week, within 30 days, coming up. Staff record an **outcome** once per policy per expiry date and never edit it: `RENEWED`, `MOVED` (another insurer), `DECLINED` (client), `LAPSED`; anything other than renewed needs a reason. Recording changes no policy, raises no invoice and posts nothing.

## 6. Endorsements (`InsBrokEndorsementService`, V1387)

A record of mid-term changes: type `ADD_ASSET, REMOVE_ASSET, CHANGE_COVER, CHANGE_DETAILS, OTHER`, effective date, description (3 to 1000 characters), optional premium change. Steps: `REQUESTED → SUBMITTED → CONFIRMED`, or `DECLINED` from requested or submitted. Editable only while requested; confirmed and declined are final. **Recording or moving one changes nothing on the policy, raises no invoice and posts nothing**; staff update the policy separately.

## 7. Claims assistance (`InsBrokClaimService`, V1388)

A log: `REPORTED → SENT → ASSESSMENT → SETTLED / REJECTED → CLOSED`, with early close (withdrawn) from reported, sent or assessment; steps never go back. Settling needs an amount; rejecting or closing a claim that was not settled needs a note. Amounts are notes only: nothing is paid, posted or counted towards commission. Editable only while just reported; closed is final. The brokerage does not decide a claim.

## 8. Complaints (`InsBrokComplaintService`, V1389)

Register: `RECEIVED → INVESTIGATING → RESOLVED → CLOSED` (steps never go back), handler, outcome, days open shown. **No response-time targets and no standard claimed.** Editable only while just received; closed is final.

## 9. Leads (`InsBrokLeadService`, V1386)

Name, type, contact, source, interest, optional expected premium, short note; the company's own pipeline stages (nothing pre-filled); open → **won** (creates a client from name, type, contact only; no policy, invoice or ID number; asks for confirmation) or **lost** (reason required); a closed lead cannot be reopened. Leads belong to their owner (adviser access applies to the owner; branch access does not).

## 10. Onboarding checklist (`InsBrokOnboardingService`, V1383)

Admins list the items asked of each client type (nothing pre-filled, so no legal checklist is implied); starting onboarding copies the active items to the client (refused if none set up or already started). Item steps `REQUESTED → RECEIVED` (needs a reference to where evidence is kept, not an ID number) `→ VERIFIED` (admin; needs received first) or `WAIVED` (reason of 3+ characters; managers may). **Decisions** `APPROVED, REJECTED, ON_HOLD, REOPENED` are admin only and append-only; approving needs every required item verified or waived. An unfinished checklist **never blocks a policy**; the screen only warns.

## 11. Advice records (`InsBrokAdviceService`, V1394)

Needs and advice records typed by staff: kind `NEEDS` or `ADVICE`, with a decision `ACCEPTED`, `DECLINED` or `DEFERRED`. A saved record is **never changed or removed**: a correction is a new entry pointing at the original. Nothing is rated, suggested or checked and no standard is claimed.

## 12. Representatives and training (`InsBrokGovernanceService`, V1392)

Who acts for the brokerage (name, optional linked user, role, a licence or registration **reference typed by staff and kept exactly as typed**, start and optional end date) and training entries (activity, provider, date, hours). Active, suspended (can be reinstated) or ended (final; needs an end date not before the start nor in the future). Training entries are add-only; a wrong one is **voided with a reason** and left out of the hours. The list marks end dates past or within the company's window (default 60 days, 14 to 365) and may show a yearly-hours figure as a note, never a target. No regulator check, no reminders.
