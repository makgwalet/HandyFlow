# Insurance Brokerage module: current-state audit (Phase 0)

**State after patch 0857.** A Quotes section keeps an insurer product list, quote requests, typed-in quotes and a saved side-by-side comparison; the lowest premium is marked within a payment frequency, and accepting a quote creates a quote-status policy (both chosen by the owner). Nothing is fetched from insurers, bound, invoiced or posted. **Earlier, after patch 0856.** A Representatives section records who acts for the brokerage and their training hours; it is a record only, with no regulator checks, no compliance claims, no targets and no reminders. **Earlier, after patch 0855.** Branches and a see-all permission are built (BRK-12, rest): company-named branches, one per client and per person, an optional per-company switch (off by default) and INSURANCEBROKERAGE_VIEW_ALL, which no role holds until an owner grants it. Leads are not limited by branch. **Earlier, after patch 0854.** A Client fees section records fees charged to clients (company-named fee types, amounts typed by staff, paid or waived); it is a record only, with no invoice, no ledger entry and no effect on commission. **Earlier, after patch 0853.** A Complaints register records client complaints with a handler and an outcome, showing days open; it sets no response-time targets and claims no standard is met. **Earlier, after patch 0852.** A Claims section logs claims the brokerage helps with, from report to the insurer's answer; amounts are notes only and nothing is paid, posted or counted towards commission. **Earlier, after patch 0851.** An Endorsements section records mid-term policy changes from request through the insurer's answer; it is a record only and changes no policy, invoice or ledger entry. **Earlier, after patch 0850.** A Leads section tracks possible clients through company-named pipeline stages to won or lost; winning creates a client from name and contact details only (no policy, no invoice). **Earlier, after patch 0849.** A Renewals section lists policies due within a per-company look-ahead (default 90 days) and lets staff record what happened (renewed, moved, declined, lapsed) once per expiry; it changes no policy and raises no invoice. **Earlier, after patch 0848.** Clients now carry a company-defined stage and segments, and a log of short staff-typed contact notes with follow-up dates (no mailbox syncing, no identity numbers). **Earlier, after patch 0847.** Clients now have an onboarding checklist: items are company-defined per client type, nothing is pre-filled, verifying and deciding are admin only, and an unfinished checklist only shows a warning (policies are never blocked). **Earlier, after patch 0846.** Plan 4.1 started: people around a client (directors, trustees, a spouse, authorised contacts) and groups of related clients. Not yet built from 4.1: client status stages, segmentation, communication history, profitability, the full Client 360 screen. Plan 4.3 (onboarding checklist) is next. **Earlier, after 0845:** A commission payment can post to the ledger when a bank account is chosen, and a repeat of the same amount within 2 minutes is refused (BRK-03 done); a zero-premium activation raises no invoice (BRK-06 done). BRK-04 (reversing revenue on cancel) stays as flagged-only, by owner decision. **Earlier, after 0844:** The expiry reminder is fixed (BRK-10): at 30, 14 and 7 days, naming the client, to admins plus the client's adviser. EXPIRED is still marked the day after the end date, by owner choice. **Earlier, after 0843:** Adviser access is built (BRK-12, in part): an adviser on each client and an optional per-company switch, off by default. When on it limits clients, policies, commission invoices, expected commission, clawbacks and the invoices-to-review list; insurer statements become admin-only. Not limited: the history and insurer/agreement settings. Finer permissions and branches are not built. **Earlier, after patch 0841:** Commission invoice numbers are now one running number per company (BRK-11, built). **Earlier, after patch 0840:** A change history is recorded (BRK-13) and policy edits after activation are now visible in it (BRK-05, recorded but not blocked). Clawbacks are recorded and cancelled or lapsed policies flagged (0839); the ledger is not corrected for BRK-04. Insurer statements and matching are built (0838). Insurer agreements, expected commission and an optional client invoice are built (0837). Still not built: statement upload from a file, splits, clawbacks (BRK-04), client fees, BRK-02 is now a setting (0836), defaulting to zero. Fixed in 0835: BRK-07, BRK-08, BRK-09, BRK-15, and BRK-03 in part (server-side overpayment guard and a payment history; a repeated request is not yet detected and no ledger entry is made on payment). BRK-14 started (rules and wiring tests; no Spring tests). Everything else below is still open.

Audit date 2026-12-18, against the plan "HandyFlow Insurance Brokerage: Deep Product, Architecture and Commercial Plan". Everything below was read in the code at
`platform/.../insurancebrokerage` (4 controllers, 5 services, 4 entities, 1 migration V268 plus the permission and catalogue rows in V269 and V586) and
`handyflow-web/src/pages/insurance-brokerage` (4 tabs, about 500 lines). Nothing was run: no Maven, no browser. No change has been made to the module yet.

## What exists today

Clients (individual or commercial), insurers (name and one contact), policies (QUOTE, BOUND, ACTIVE, LAPSED, CANCELLED, EXPIRED, RENEWED; renewal creates a new
policy row), one commission invoice per activated policy term with a revenue journal, a daily expiry sweep, and four screens (Policies, Clients, Insurers, Commission).
Access is `INSURANCEBROKERAGE_READ`, `_MANAGE`, `_ADMIN` plus the module switch. **The module has no tests.**

## Findings (each verified in the code)

| Id | Finding | Where | Risk |
|---|---|---|---|
| BRK-01 | The commission invoice is raised **to the policyholder (client)** for commission that, for most brokerages, the **insurer** pays. There is no expected commission, no insurer statement and no insurer-side receivable. Whether this is right depends on how the brokerage is paid. | `InsBrokCommissionInvoiceService.issueForPolicy` | Revenue model. Decision needed. |
| BRK-02 | VAT on commission is hard-coded to zero, with a comment saying the treatment is unconfirmed. | same, `vatAmount = BigDecimal.ZERO` | Accounting and tax. Decision needed; I make no tax claims. |
| BRK-03 | Recording a payment never clears the receivable in the ledger: the journal on issue is Dr Receivable, Cr Revenue, and **nothing posts when it is paid**, so the receivable only grows. The screen says so. The server also accepts a payment larger than the balance (only the screen checks), keeps one running total with no payment history, and a repeated request records the money twice. | `recordPayment`, `InsBrokCommissionInvoice.recordPayment`, `CommissionTab` | Ledger correctness. |
| BRK-04 | Cancelling, lapsing or expiring a policy leaves its commission invoice and revenue untouched. No credit note, reversal or clawback exists. | `InsBrokPolicy.cancel/markLapsed/markExpired` | Revenue overstated. |
| BRK-05 | A policy can be edited after activation, including premium and commission rate. The issued invoice is not touched and nothing records the change. | `InsBrokPolicy.update` (only blocks terminal states) | Policy and invoice disagree silently. |
| BRK-06 | Activating a policy with no premium creates a zero-value invoice and posts a zero journal. | `issueForPolicy` | Noise in the ledger. |
| BRK-07 | Creating a quote does not check that the client and insurer belong to this company or are active. | `InsBrokPolicyService.createQuote` | Data integrity and cross-company reference. |
| BRK-08 | Almost no input checks: commission rate not limited to 0 to 100, premium and sum insured can be negative, start can be after expiry, line of business, client type and premium frequency are free text, email and phone unchecked, no length limits that match the columns. | the request records | Bad data in the book and in revenue. |
| BRK-09 | The "renewal chain" returns only the policy and its direct renewal, not the whole history. | `InsBrokPolicyRepository.findRenewalChain` | Misleading screen. |
| BRK-10 | The expiry sweep re-sends a reminder **every day** for the last 30 days, to company administrators only (no adviser or owner), naming the client by internal id, not by name. It also marks a policy EXPIRED the day after expiry, even if a renewal is in progress. | `InsBrokNotificationScheduler` | Noise, and the wrong people are told. |
| BRK-11 (built in 0841: one running number per company; old invoices keep their numbers) | Commission invoice numbers restart at IB-CI-00001 **for every client**, so two clients can hold the same invoice number, and the journal reference is that number. | `InsBrokNumberGenerator` | Duplicate references in the ledger. |
| BRK-12 (built in 0842 and 0843 in part: adviser per client, optional switch; branches and finer permissions not built) | Permissions are coarse. ADMIN can do nothing MANAGE cannot. Everyone with READ sees every client, client identity or registration number, every policy and all commission. No adviser, branch or team scope. | all four controllers | Privacy and separation of duties. |
| BRK-13 | No history: nothing records who changed a client, policy or invoice, or when. | whole module | Audit. |
| BRK-14 | No tests exist for any of the module. | `src/test` | Everything above is unprotected. |
| BRK-15 | The commission screen colours "PARTIALLY_PAID" but the server's status is "PARTIAL", so partly paid invoices show with no colour. | `CommissionTab`, `InsBrokCommissionInvoice` | Cosmetic. |

## Not built (from the plan), in the plan's priority order

Commission agreements, expected commission, insurer statements, reconciliation, splits and clawbacks, client fees (plan 4.10 and 4.11); granular permissions and scopes (6);
Client 360, relationships and groups (4.1); leads and pipeline (4.2); onboarding, FICA and risk workflow (4.3); FSP and representative governance with CPD (4.4); needs analysis and
advice records (4.5); insurer product catalogue and quote comparison (4.6); endorsements and policy servicing (4.7); renewal intelligence (4.8); claims assistance (4.9);
complaints (4.12); client portal; enterprise branches and reporting; integrations. None of these exist in code today.

## What I will not do without your decision

- Change how commission is invoiced or who it is invoiced to (BRK-01).
- Change VAT treatment (BRK-02). I can add a configurable setting, but the treatment itself has to come from the brokerage's own tax adviser.
- Claim FAIS, FICA or POPIA compliance. Compliance features would record and enforce your own controls; they would not certify anything.
- Add AI to advice or placement.

## Owner decisions recorded (2026-12-18)

- First round: safe fixes first (done in 0835).
- Commission payer: **both**, kept as two separate processes (insurer commission, and client fees). Insurer side started in 0837 (agreements and expected commission); client fees not built yet.
- VAT: a **per-company setting, off (zero) by default**, to be filled in only after the brokerage's tax adviser confirms. Built in 0836.
- First-release lines: **all, configurable**. The server accepts MOTOR, PROPERTY, HOME, EQUIPMENT, COMMERCIAL_ASSET, LIABILITY, OTHER for now (list in `InsBrokRules.LINES`).

## Proposed order

1. Round one, behaviour-preserving safe fixes: tests (BRK-14), checks on input and on client and insurer ownership (BRK-07, BRK-08), a server-side payment guard and a record of each payment (BRK-03, partly), the renewal chain (BRK-09), the status colour (BRK-15). No change to who is invoiced or to VAT.
2. Decisions, then the commission correctness work (BRK-01 to BRK-06, BRK-11).
3. Granular permissions with scopes (BRK-12), and a history of changes (BRK-13).
4. Then the plan's Phase 1 onward: Client 360, onboarding, FSP governance.
