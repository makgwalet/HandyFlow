# Module Combinations Audit

Dec 1, 2026 · @Thabang

What happens when a tenant subscribes to some modules and not others, where it breaks, and the rules that keep every combination working. Read from the code in the current worktree; nothing was run.

## 1. Short answer

**Today nothing breaks, but only because nothing is locked.** Module entitlement runs in report-only mode by default, so every tenant can reach every module's API. Underneath, modules call each other without asking whether the tenant has the other module. Three things follow:

- **Hidden data.** Earthmoving creates contracts in Contracting, HR creates employment contracts in Contracting, Security writes disciplinary records into HR, and Invoicing, POS, Clinic and others write journals into Accounting. That happens even for tenants who never bought those modules, so they get data in modules they can't see.
- **Dead ends once enforcement is switched on.** Earthmoving links to a Contracting page the tenant can't open. Invoicing's payment and refund dialogs read bank accounts from Accounting, so an Invoicing-only tenant can't refund.
- **Gaps between modules that should talk.** Security's approved billing drafts never become invoices, and Earthmoving can create invoice drafts for a tenant whose menu doesn't show Invoices.

The fix is not per-module patches. Give every module-to-module seam one declared behaviour for “the other module is not on” (section 5), test each seam both ways, then switch enforcement on module by module.

## 2. How module access works today

| Layer | What it does | Gap |
| --- | --- | --- |
| Is the module on? | `EntitlementService.isModuleActive`: plan features, plan modules, tenant module rows, module subscriptions | Fine; one answer for the whole platform |
| API gate | `ModuleEntitlementInterceptorConfig` maps URL prefixes to modules. Default `handyflow.entitlement.enforce=false`: logs ENTITLEMENT-REPORT and lets the call through | Nothing is refused today unless a module is listed in `enforce-modules` |
| Unmapped APIs | Invoicing, CRM and catalogue are not mapped (“free core”); approvals, documents, evidence, notifications, audit are shared services | Invoicing is actually a priced catalogue row (R199), not free |
| Report-only modules | projects, auditor, accountant, ap have no catalogue row, so they are never refused | Fuel and Supply chain call AP regardless |
| In-process calls | Facades between modules (78 cross-module facade imports) and event listeners | **No entitlement check at all** |
| Some module code | Fuel, Legal compliance, Security, Training provider and others call `requireModule` inside their own services | Guards their own entry points, not the calls they make to others |
| Web menu | `useSubscribedModules` shows CRM and Catalogue always, plus modules marked accessible | Invoicing is not in the always-on list |
| Web pages | No module check on links or buttons that open another module | Links lead to pages the tenant cannot use |

## 3. What happens per combination

| Tenant has | Missing | Today (report-only) | Once enforced | Should be |
| --- | --- | --- | --- | --- |
| Earthmoving, Invoicing | Contracting | Hire contracts and extension addenda are created in Contracting; the tenant can open them because nothing is locked | “Open Contracting to complete, send or sign it” goes nowhere; contracts can't be signed; extensions stay unsigned | Earthmoving offers a simple hire agreement of its own (PDF, signed on delivery or accepted on the quote link); contract buttons hidden; upsell hint |
| Earthmoving | Invoicing | Billing run creates draft invoices through the Invoicing facade; Invoices is missing from the menu | Same; drafts are invisible | Invoicing included with every paid module, or the billing run stops at charges and offers a CSV export |
| Invoicing | Accounting | Each issue, payment, receipt, credit note and refund tries to post. If no chart of accounts exists: a failure row per document. If something seeded a chart: a full ledger builds up silently | Payment and refund dialogs call the Accounting bank-account API and get 403; refunds need a bank account so cannot be made | No posting, no failure rows; bank accounts readable by Invoicing; on adding Accounting later, offer to bring history in |
| Security, Invoicing | Accounting | As above, plus Security billing previews and approved drafts stay in Security | Same | Security's approved draft becomes an Invoicing draft; Accounting as above |
| Security | HR | Guard complaints write disciplinary records into HR; HR employee search works | HR records exist the tenant can't see | Without HR: complaint stays in Security; no HR link offered |
| HR | Contracting | Every new employee gets a draft employment contract in Contracting | Hidden drafts pile up | Only when Contracting is on |
| POS, Clinic, Warehousing, Property, Legal practice and others | Accounting | Facade posting seeds a chart of accounts and posts journals | Shadow ledger the tenant can't open | Same rule as Invoicing |
| Fuel, Supply chain | AP | AP calls always work (AP has no catalogue row) | Unchanged | Decide whether AP is sold; if so, same rule |
| Any | Approvals, documents, evidence, notifications | Shared services; work | Unmapped; work | Keep as platform services, free with any module |

## 4. Findings

| # | Finding | Where | Severity |
| --- | --- | --- | --- |
| F1 | Entitlement is report-only by default; any tenant can use any module's API | `billing/config/ModuleEntitlementInterceptorConfig.java` (`enforce:false`) | High: revenue leak, and every seam below is hidden by it |
| F2 | Facades and event listeners never check whether the other module is on | 78 cross-module facade imports; listeners in accounting, contracting, security, marketing, fleet | High |
| F3 | Earthmoving creates Contracting drafts and links to Contracting regardless | `earthmoving/.../EarthHireContractService.java`, `HireContractDialog.tsx` | High for Earthmoving-without-Contracting tenants |
| F4 | HR creates a draft employment contract for every new employee | `contracting/.../ContractingHrEventHandler.java` | Medium |
| F5 | Security writes disciplinary records into HR | `security/.../GuardComplaintService.java` | Medium |
| F6 | Invoicing events post to Accounting for every tenant; result depends on whether a chart of accounts happens to exist | `accounting/.../InvoicingAccountingEventHandler.java` (looks up accounts without seeding); `AccountingService` seeds on any facade post | High: inconsistent books on upgrade |
| F7 | POS, Clinic and others post through the Accounting facade, which seeds a chart and posts | `PosService`, `ClinicBillingService` and others calling `postOnceOrRecord` | High, same reason |
| F8 | Invoicing payment, refund and write-off screens read bank accounts from the Accounting API | `pages/invoicing/dialogs.tsx`, `WriteOffPanel.tsx` | High once Accounting is enforced: refunds impossible |
| F9 | Invoicing is a priced module, but the API treats it as free core and the web menu does not | `module_catalogue` row 'invoicing' R199; `ModuleEntitlementPaths` comment; `navigation/modules.ts` `CORE_ALWAYS` | Medium: modules make invoices a tenant can't see in the menu |
| F10 | Security approved billing drafts never become invoices | `security/.../InvoiceDraftService.java` (“Not invoices: no number, nothing is sent”) | Medium: Security + Invoicing tenants re-key every invoice |
| F11 | Invoicing webhooks go out through Security's webhook subscriptions | `security/.../InvoicingWebhookListener.java` | Low: Invoicing-only tenant cannot set up webhooks |
| F12 | The 403 message shows a literal '%s' instead of the module name | `billing/FeatureGuard.java` (`.formatted` applies to the second string only) | Low, one-line fix |
| F13 | AP, Projects and Auditor can never be refused (Accountant now has a catalogue row, patch 1025) | `ModuleEntitlementPaths.REPORT_ONLY` | Decision needed |

## 5. Rules for every module seam

A seam is any place one module calls, listens to, or links to another. Every seam gets one of three declared behaviours when the other module is off:

| Behaviour | Meaning | Example |
| --- | --- | --- |
| Skip | Do nothing, write nothing, log nothing as a failure | Invoicing event and no Accounting: no journal, no failure row |
| Fall back | Do a simpler version inside the calling module | Earthmoving without Contracting: its own hire agreement PDF |
| Offer | Hide the action and show a short “Available with X” hint | Earthmoving's Open in Contracting button |

Rules:

1. **One check.** Every seam asks `Modules.isOn(tenant, key)` (a thin wrapper over `BillingFacade.isModuleActive`, cached per request). No module invents its own.
2. **Never write into a module the tenant cannot open.** No hidden contracts, HR records or journals.
3. **Producers never depend on consumers.** Invoicing issues the invoice whether or not Accounting exists; the Accounting listener decides to skip.
4. **Shared services are free and always on:** approvals, documents, evidence, notifications, audit, webhooks, and a small bank-accounts list that Invoicing and Accounting both use.
5. **Core billing is always on:** Customers, Catalogue and Invoicing come with any paid module, because almost every module ends in an invoice. If Invoicing must stay priced, the modules that create invoices must check it and fall back.
6. **Turning a module on later catches up.** Each module defines what it brings in on activation (for Accounting: replay invoices, payments and credits from a chosen date, using the existing posting keys so nothing posts twice).
7. **Turning a module off keeps its data read-only.** Seams go back to skip, fall back or offer.
8. **The web asks the same question.** A `useModule(key)` hook hides links and buttons; pages never call another module's API without it.
9. **Every seam has a two-way test:** other module on, other module off.
10. **Enforcement goes on one module at a time,** after its seams pass and its ENTITLEMENT-REPORT log lines are understood.

## 6. What this means for contract billing

The billing plan design must work in every combination, not only the full set.

| Tenant has | Billing plan behaviour |
| --- | --- |
| Invoicing only | Plans made from accepted quotes; usage typed in; once-off, recurring, minimum, prepaid and deposit all work; the quote acceptance is the agreement |
| + Contracting | Plan can point at a signed contract version; amendments move dates and rates |
| + Earthmoving | Earthmoving sends priced charge lines from meters; without it, hours are typed in |
| + Accounting | Deferred income for prepaid blocks, deposit liability, revenue on use. Without Accounting, the plan still tracks balances; on activation, it posts the opening deferred income and deposits held |
| Earthmoving without Contracting | Earthmoving's own simple hire agreement, or the accepted quote, is the agreement; no Contracting drafts are made |
| Earthmoving without Invoicing | Only if Invoicing stays priced: Earthmoving keeps its charges and offers an export; no plans |

Add to the plan's phase 1: the seam rules above for every call billing plans make (Contracting, Earthmoving, Accounting), with on/off tests.

## 7. Fix order and decisions

| Step | Work | Fixes |
| --- | --- | --- |
| 1 | `Modules.isOn` wrapper and `useModule` hook; fix the '%s' message | F12, groundwork |
| 2 | Accounting listeners and facade posting skip when Accounting is off; no failure rows, no chart seeding | F6, F7 |
| 3 | Bank accounts readable without Accounting (shared list) | F8 |
| 4 | Decide Invoicing free with any paid module, then align catalogue, API comment and web menu | F9 |
| 5 | Earthmoving fallback hire agreement and hidden Contracting links; HR employment-contract drafts only with Contracting; Security complaints only write to HR with HR | F3, F4, F5 |
| 6 | Security approved drafts become Invoicing drafts | F10 |
| 7 | Webhooks as a shared service | F11 |
| 8 | Seam on/off tests; catch-up on activation for Accounting | Rules 6 and 9 |
| 9 | Switch enforcement on per module, starting with modules whose seams are done | F1 |
| 10 | Data clean-up: hidden contracts, HR records and shadow journals already created for tenants without those modules (report first, delete only with sign-off) | Existing data |

Decisions for you:

| # | Question | Recommendation |
| --- | --- | --- |
| M1 | Is Invoicing free with any paid module? | Yes, with Customers and Catalogue |
| M2 | When Accounting is added later, bring history in? | Offer it, from a date the tenant picks, default start of the current VAT period |
| M3 | Shadow journals already posted for tenants without Accounting | Keep but hide; replay rules decide on activation; report counts first |
| M4 | Earthmoving without Contracting | Simple hire agreement in Earthmoving, plus quote acceptance |
| M5 | AP, Projects, Auditor (Accountant became a paid module in patch 1025) | Give them catalogue rows or declare them platform services |
