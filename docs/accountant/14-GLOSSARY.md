# Glossary

Plain meanings of the words used in the Accountant module, its screens and these documents. South African terms are explained where a reader outside the practice might not know them.

## Practice and clients

| Term | Meaning |
|---|---|
| **Practice** | The accounting firm using the module. One practice is one tenant. |
| **Client** | A person or business the practice acts for. |
| **Client group** | A named set of related clients (a family and its companies, for example), used to filter lists and print one combined statement. |
| **Ownership / director link** | A recorded relationship between two clients: one owns, or is a director of, the other. FICA and PEP checks use these links. |
| **Branch** | An office of a multi-office practice. Clients and staff can be tied to a branch. |
| **Engagement / financial year** | The work for one client for one year. It moves through preparation to review and sign-off. |
| **Lifecycle** | The client's relationship stage: Onboarding, Active, Paused, Offboarding or Closed. Some moves need readiness checks. |
| **Readiness check** | The list of things that must be in place before a lifecycle move (identity documents verified, for example). A partner can override with a written reason. |
| **Needs attention** | The practice-wide screen that shows late documents, FICA gaps, deadlines at risk, overload, old WIP and low realisation. |

## Money

| Term | Meaning |
|---|---|
| **WIP (work in progress)** | Time recorded for a client that has not yet been billed. |
| **Fee note** | The practice's request for payment for its work. It is **not** a VAT tax invoice. |
| **Tax invoice** | A VAT tax invoice issued from a fee note. Off by default; needs a gate to be opened. Once issued it can never change. |
| **Credit note** | A separate immutable document that reduces a tax invoice. |
| **Realisation** | Billed value as a share of standard value of time. Low realisation means work is being written off or discounted. |
| **Debtors / outstanding** | Fee notes issued and not yet paid in full. |
| **Ageing** | Outstanding amounts grouped by how long they have been unpaid. |
| **Posting** | Creating the ledger entries that a fee note or payment implies. A posting that cannot be built is queued and flagged rather than lost. |
| **Finance figures** | WIP, debtors, fee notes and journals appear only for people with `ACCOUNTANT_FINANCE_READ`. |

## Books

| Term | Meaning |
|---|---|
| **Client journal** | A bookkeeping entry in the client's own books (not the practice's). Stored in `prac_journals`. |
| **Posted** | A journal approved and applied to the client's books. The person who prepared it cannot post it. |
| **Accounting month / period** | A calendar month of the client's books. It can be closed, after which entries into it are refused (`PERIOD_LOCKED`), and reopened by someone with the reopen permission, with a reason. |
| **Chart of accounts** | The client's list of ledger accounts. |

## Compliance

| Term | Meaning |
|---|---|
| **FICA** | The Financial Intelligence Centre Act, 2001. It requires an accountable institution to identify and verify clients and keep records. |
| **Accountable institution** | A business listed in a schedule to FICA that carries the duties. Whether the practice is one is a setting on the practice, not assumed. |
| **FIC** | The Financial Intelligence Centre. |
| **KYC** | Know your client: identity and verification information. |
| **PEP** | Politically exposed person: someone in a prominent public position, or a close family member or associate. A PEP raises the risk rating. |
| **Beneficial owner** | The person who ultimately owns or controls a client entity. |
| **Risk rating** | Low, Medium or High, recorded for a client. The system can suggest one from existing data; a person confirms it. |
| **Risk rule set** | The versioned list of points per risk factor and the Medium and High thresholds. A new version must be proposed by one person and approved by the named compliance officer. |
| **Compliance officer** | The named person responsible for the practice's FICA compliance. |
| **Immutable record** | A row that the database refuses to change or delete (tax documents, risk assessments). |
| **POPIA** | The Protection of Personal Information Act, 2013. |

## Tax

| Term | Meaning |
|---|---|
| **SARS** | The South African Revenue Service. |
| **VAT** | Value-added tax. A VAT vendor number is ten digits starting with 4. |
| **TCS PIN** | The Tax Compliance Status PIN that SARS issues to show a taxpayer is in good standing. The module reminds staff when one is about to expire. |
| **Tax deadline** | A due date for a return or payment for a client. |
| **Tax rule version** | A dated set of tax parameters used by the practice. A new version must be proposed and then approved by a named practitioner. Note that the deadline engine does not yet read approved versions (see 12). |
| **Reviewing practitioner** | The named, registered professional who approved a tax rule version. |

## Access and control

| Term | Meaning |
|---|---|
| **Permission** | A named right such as `ACCOUNTANT_JOURNAL_POST`. Roles hold permissions. |
| **Legacy permission** | `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ`, still accepted until retired from roles. |
| **All clients** | `ACCOUNTANT_ALL_CLIENTS`. Without it a person sees only clients assigned to them. |
| **Segregation of duties** | The rule that the person who prepared something cannot also approve it. |
| **Sign-off** | The partner's final approval of an engagement. It locks the engagement. |
| **Workpaper** | A working file supporting an engagement, reviewed by someone other than its preparer. |
| **Gate** | A condition that must be satisfied before a feature can be used, such as the four conditions for tax invoices. A closed gate returns `GATE_CLOSED`. |

## Technical

| Term | Meaning |
|---|---|
| **Tenant** | One practice's data space. All queries are scoped to it. |
| **Modulith** | A single deployable application split into modules whose dependencies are checked by tests. |
| **`*Rules` class** | A class of pure decision logic with no database, so it can be tested alone. |
| **Scheduler** | A job that runs at a set time each day (Africa/Johannesburg). |
| **Snapshot** | A daily saved set of counts used for trends. |
| **Portal** | The separate login where the practice's clients see their fee notes, documents, requests and deadlines. |
| **Grant** | A client's access to one practice client through the portal. |
