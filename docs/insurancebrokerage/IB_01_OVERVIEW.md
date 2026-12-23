# Insurance Brokerage module: overview

**Audience:** owner, product, support, new developers. **Status:** describes the module as built after patch 0934. Nothing here is a legal, tax or regulatory claim. The module records what staff do and calculates only what its rules say; it does **not** certify FAIS, FICA, POPIA, TCF or any other compliance, does not give advice, and has not been declared production-ready merely because the build passes.

## What it is

Insurance Brokerage is the HandyFlow module for a South African **short-term insurance broker** ("personal and commercial lines") that places clients with insurers and earns commission. It keeps clients and their related people, insurers and their products, quotes and comparisons, the policy lifecycle (quote, bind, activate, renew, lapse, cancel), the brokerage's commission (what insurers agreed to pay, what is expected, what insurer statements actually paid, clawbacks), optional client commission invoices with credit notes, client fees, and the service records around a client: leads, onboarding checklist, advice records, endorsements, claims assistance, complaints, representatives and training. A read-only **private client link** lets a client see their own policies, invoices and shared documents.

It is multi-tenant: every row carries a `tenant_id`; every query is limited to the signed-in company.

## Screens (`/insurance-brokerage/:section`)

Section list from `INSURANCE_BROKERAGE_SECTIONS` in `handyflow-web/src/navigation/moduleSections.ts`. All need a brokerage role except where noted.

| Screen | What it does |
| --- | --- |
| Leads | Possible clients through the company's own pipeline stages to won or lost |
| Policies | Quote → bound → active; renew, lapse, reinstate, cancel; splits; documents; history |
| Clients | Register, adviser, stages/segments, branches (admin), onboarding checklist, people and groups, contact notes, client link |
| Insurers | Insurer master data, products |
| Renewals | Work list of policies due and of expired ones with no outcome |
| Endorsements | Mid-term change requests as a record |
| Claims | Claims assistance log |
| Complaints | Complaints register |
| Representatives | Who acts for the brokerage, and their training hours |
| Quotes | Product list, quote requests, quotes, comparisons |
| Find a client | Client search and a read-only one-page summary |
| Commission | Settings card, agreements, expected commission, insurer statements, invoices, payments, credit notes, clawbacks, invoices to review |
| Client fees | Fees charged to clients (record only) |
| Income | Recorded income over a date range (admin or see-all only) |
| Adviser statement | One adviser's share of recorded income for a month, with CSV |

Settings and branch switches are reached from the Commission and Clients screens (admins). The public client page is `/brokerage-client/:token`.

## What it deliberately is not

- **Not an insurer system.** Nothing is sent to or fetched from insurers; quotes, premiums and statement lines are typed by staff or read from a CSV the staff upload, and a person confirms every match.
- **Not a second ledger.** The commission invoice is the **only** thing that posts to Accounting (AR, revenue, VAT output; payments with a chosen bank account; credit notes reverse). Expected commission, statements, clawbacks, fees, splits, income and adviser statements post nothing.
- **Not a payout or payroll system.** Splits and the adviser statement only add up recorded income; nobody is paid from here.
- **Not a compliance engine.** Onboarding lists, advice records, complaints and representative records are records of what staff did. No standard is named, no deadline is enforced, nothing is checked against a regulator.
- **Not a source of tax treatment.** VAT on commission is a per-company rate that is **zero until set**; the treatment is for the brokerage's tax adviser. No tax rate is held in code.
- **Not AI-driven.** AI features are paused.

## Principles

1. **Off until chosen.** Adviser access, branch access, VAT, client invoice on activation (on by default, can be turned off), credit-on-cancel and the client link are switches or choices; new behaviour is off or behaviour-preserving unless an owner picks otherwise.
2. **Records are added, not edited.** Agreements, clawbacks, credit notes, onboarding decisions, contact notes, advice records, history, renewal outcomes, training entries and closed statements are corrected by a new entry, an ending or a void, never an edit.
3. **No identity numbers in the change history.** Free-text fields refuse 13 digits in a row (the shape of an ID number) through `InsBrokRules.looksLikeIdNumber`, and the history records field names, amounts, dates and counts, never names, notes or contact details.
4. **Out of reach looks like "not found".** A record outside a person's adviser or branch reach answers "not found", so existence is not revealed.
5. **Two or more safe steps for money.** The module never guesses a commission rate, never guesses an account, and never blocks a sale because the chart of accounts lacks an account; it records the failure for the accountant.

## Document set

See `IB_00_INDEX.md`. The patch-by-patch history is `INSURANCEBROKERAGE_CHANGELOG.md`; the 18 Dec 2026 audit and its findings (BRK-01 to BRK-15) are in `BROKERAGE_STATUS.md`.
