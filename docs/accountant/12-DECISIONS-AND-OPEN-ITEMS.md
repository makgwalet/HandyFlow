# Accountant: decisions and open items

The record of what was decided, what is waiting on whom, and what the engineering backlog is. Updated 2026-12-03.

Contents: [1 Decisions made](#1-decisions-made) · [2 Waiting on the practice](#2-waiting-on-the-practice) · [3 Gated features and what unlocks each](#3-gated-features-and-what-unlocks-each) · [4 Engineering backlog](#4-engineering-backlog) · [5 Risks to watch](#5-risks-to-watch)

---

## 1. Decisions made

| Date | Question | Decision | Effect |
|---|---|---|---|
| 2026-12-26 | Is Accountant always on for everyone (decision M5) or a paid module? | **Paid module.** Catalogue row `accountant` at R0 (set the price later in the catalogue); practices already using it (a profile or any client) keep it as ACTIVE; nobody else sees it until it is activated for them. The guard stays in report-only mode until `ENTITLEMENT_ENFORCE_MODULES=accountant` is set. | Patch 1025, V1513. The plan's editions and per-client rates are **not** loaded. |
| 2026-12-03 | Split `ACCOUNTANT_WRITE` into domain permissions | **Approved**, on condition nobody's effective access changes | V1082 (14 write permissions) and V1083 (5 read permissions), granted to every holder of the legacy permission. Endpoints accept old or new until the legacy ones are retired |
| 2026-12-03 | VAT tax invoices or fee notes | **Not confirmed.** Do not assume the practice is VAT registered | Fee notes, tax invoices and credit notes are separate document types. Tax invoices are built but **off**, gated on a VAT registration confirmation, a valid VAT number, an approved `VAT_INVOICE` rule set and a switch. Group billing is not built until legal entity, supplier, recipient and VAT treatment are established. The group statement remains a view |
| 2026-12-03 | Named tax practitioner | **Not yet named** | Versioned tax rule tables exist; rules stay in `TAX_RULES_PENDING_APPROVAL`. Approval needs a named reviewer, registration number, approval date and a SARS or legislative reference |
| 2026-12-03 | Administrator and the sensitive permissions | **Not by default**: journal posting no, FICA approval no, workpaper review no; payment recording only if operationally needed and kept separate from approval | Applies to **new and future** role templates. Existing holders keep access until the practice reviews them. `check-legacy-readiness.sql` lists current holders |
| 2026-12-03 | Capture PEP, country and business type | **Yes**, as a structured FICA risk profile | PEP status belongs to the **people linked to a client**, not one yes/no on a company. Foreign PEP is high; domestic PEP needs an individual assessment. Restricted access, source, history. First confirm the practice is an accountable institution |
| 2026-12-03 | Who signs off risk weights | **Compliance officer not yet named.** Officer proposes; senior management approves; the administrator configures without approval authority | Versioned rules with effective dates, approval history, reason for change; old assessments never silently overwritten. Approval is blocked until an officer is named |
| 2026-12-03 | Retiring the legacy permissions | As two hand-run scripts, not a migration | `check-legacy-readiness.sql` and `retire-legacy-permissions.sql` (dry run by default, `-v apply=on` to apply, prints the undo list) |

### Design decisions taken while building (not explicitly asked for)

| Decision | Reason |
|---|---|
| A branch organises clients but does not restrict visibility | Restricting is a change to access and billing that needs a decision (does a branch manager see only their office?) |
| The deadline engine does **not** yet read an approved tax rule set | So no unchecked table drives deadlines and nothing carries an "approved" label while the content is unreviewed |
| Credit notes are recorded and numbered but not posted to the ledger | Needs an accounting decision about the reversal accounts |
| Usage is metered, not limited | Pricing tiers are not final |
| Risk suggestion never changes a rating | Compliance judgement stays with a person |
| No list of high-risk countries is supplied | It belongs to the compliance officer and is part of the approved version |
| Recurring service runs bill no VAT automatically | VAT treatment is an open decision |
| Pausing a client does not stop reminders or recurring runs | Not built; needs a decision on what "paused" should do |
| Document checklist matches names and wording only | Reading inside documents needs a provider, privacy and cost decision |

## 2. Waiting on the practice

| # | Input needed | From | Unblocks |
|---|---|---|---|
| 1 | **Is the practice an accountable institution**, and under which item | Practice and legal adviser | The right basis for FICA duties; the confirmation on the profile screen |
| 2 | **Name the compliance officer** | Practice | Approval of any risk rule set |
| 3 | **Approved risk weights and the high-risk country list** | Compliance officer | Replacing the built-in "not approved" weights |
| 4 | **Name the tax practitioner**; they review the deadline rules and the VAT invoice field list | Practice | An approved `DEADLINES` set and an approved `VAT_INVOICE` set |
| 5 | **VAT registered or not**; fee notes or tax invoices | Practice | Switching tax invoices on |
| 6 | **Credit note ledger posting**: which accounts reverse revenue and VAT output | Practice with its accountant | Posting credit notes and reducing the fee note balance |
| 7 | **Final pricing tiers** | Product owner | Usage limits, warnings and billing from usage |
| 8 | **OCR or AI provider** for reading documents | Product owner and information officer | Document intelligence beyond name matching |
| 9 | **Retention rules for PEP and risk data**, and a privacy notice | Information officer | A retention schedule; any deletion tool |
| 10 | **Branch visibility**: should staff see only their own branch? Branch billing details? | Practice | Branch-restricted access; branch letterheads and numbering |
| 11 | **Review of the built-in document checklists** | Practice | Practice-editable checklists |
| 12 | **Production document store and encryption** | Platform operator | Compliance answer on data at rest |
| 13 | **Whether a read audit of FICA profiles and PEP checks is required** | Compliance officer | Building one |

## 3. Gated features and what unlocks each

| Feature | State today | Unlocked by |
|---|---|---|
| Tax invoices and credit notes | Built, **off** | #4 approved `VAT_INVOICE` rules, #5 VAT confirmed and a valid VAT number, then the switch |
| Approved tax rules used by the deadline engine | Approval recorded; engine still uses built-in rules | #4, **plus engineering work** to load an approved set into the engine |
| Approved risk weights | Built-in defaults, labelled not approved | #2 and #3 |
| PEP and country factors in the suggested rating | Counted at 0 points under the defaults | An approved rule set that gives them points |
| Legacy permission removal | Scripts ready, dry run by default | The practice's decision per role |
| Credit note ledger effect | `NOT_POSTED` | #6 |
| Usage limits and pricing | Measure only | #7 |

## 4. Engineering backlog

Ordered roughly by risk. "Size" is a rough idea of effort: S under a day, M a few days, L a sprint.

| # | Item | Why | Size |
|---|---|---|---|
| 1 | **Add `SchedulerLease` to the accountant jobs** | Without it a second instance duplicates every reminder email | S |
| 2 | **Integration tests against a real PostgreSQL** for usage, attention, assessments, lifecycle readiness, group and branch overviews | The service SQL is the largest untested surface; it has only run against stub tables | M |
| 3 | **Run `mvn test`** and fix any Mockito failures | Mockito classes never ran in the author's sandbox | S |
| 4 | **Fix or confirm the 11 failing frontend component tests** ("document is not defined") | Pre-existing, but hides real component regressions | S |
| 5 | **Load the approved `DEADLINES` set into the deadline engine** | Approval has no effect on dates today | M |
| 6 | **Post credit notes to the ledger and reduce the fee note balance** | A credit note currently has to be mirrored by a manual journal | M (after practice input 6) |
| 7 | **Tax invoice PDF, email and portal access** | A tax invoice cannot yet be sent as a document | M |
| 8 | **Read audit for FICA profiles, PEP checks, FICA documents** | Access is controlled but not recorded | M |
| 9 | **Tenant-scope the portal's remaining client-only lookups** (fee notes, upcoming-deadline count, requests) | Defence in depth; the deadline lookup is already tenant-scoped on its own | S |
| 10 | **Pause should stop reminders and recurring runs** | A paused client still triggers both | S (after a decision) |
| 11 | **Practice-editable document checklists** | The lists are built into the code | M |
| 12 | **Per-person drill-down on Needs attention** | Counts are practice-wide only | M |
| 13 | **Branch-restricted visibility** | Needs the decision first | M |
| 14 | **Group-level billing** | Needs entity, supplier and VAT decisions first | L |
| 15 | **Tax invoice for work that has no fee note**; the R50 and R5,000 thresholds | Currently every invoice is a full invoice from a fee note | M |
| 16 | **Workpaper review notes and clearance, version comparison, templates, cross-references** | Not built | L |
| 17 | **Drop the legacy permission rows and names from code** | Clean-up once no role has held them for a release | S |
| 18 | **Split `AccountantController` and `AccountantService` by area** | 48 endpoints in one controller | M |
| 19 | **Migrate the older screens to the shared look** | Clients, Deadlines, Time, Billing, Journals, Workpapers use a denser original style | M |
| 20 | **A tool for lawful destruction of records after retention** | None exists; the immutability triggers need a deliberate bypass | M (after practice input 9) |
| 21 | **Render-check the screens not yet rendered**: Tax rules, Branches, Groups, lifecycle, checklist, links, tax documents, attention | Only type-checked | S |
| 22 | **A pipeline of prospects before a client record exists** | Lifecycle starts at onboarding | L |

## 5. Risks to watch

| Risk | Where it shows | Mitigation |
|---|---|---|
| Built-in deadline rules are wrong or out of date | Reminders for the wrong date | Treat as a helper until a named practitioner approves; the screen and docs say "pending approval" |
| A tax invoice is issued without the field list being confirmed | An invalid VAT invoice | The gate needs an approved `VAT_INVOICE` set, which needs the practitioner to confirm the fields |
| Roles still hold the legacy permissions | A "narrow" role can still do everything | `check-legacy-readiness.sql` and the retirement script |
| A suggested rating mistaken for a decision | A client wrongly treated as low risk | The screen states a Low suggestion is not a clearance; ratings change only by staff |
| Duplicate reminder emails | More than one instance | Backlog #1 |
| A hard delete of a client that has assessments | Fails (trigger) | By design; close the client |
| Unrun Mockito and SQL | Defects that appear only on a real run | Backlog #2 and #3, and the walk-through in the user guide |
| Retention left unconfigured | Data kept longer than needed, or deleted too early by hand | Agree a retention schedule (item #9) before any manual clean-up |
