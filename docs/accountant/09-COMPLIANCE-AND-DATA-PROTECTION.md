# Accountant: compliance and data protection

What personal and regulated data the module holds, who can see it, what is logged, and how the module supports (and does not satisfy) the practice's legal duties. Written for the practice's compliance officer, its information officer, and an auditor or the Information Regulator.

> **This is not legal advice.** It describes what the software does. Whether the practice is an accountable institution, what its retention periods are, and what its policies must say are for the practice and its legal adviser. Items that need that professional input are marked **Practice to confirm**. Statutory periods quoted below were checked against the sources listed at the end; confirm them again before relying on them.

Contents: [1 Roles](#1-who-is-responsible-for-what) · [2 Data inventory](#2-data-inventory) · [3 Access control](#3-access-control) · [4 Audit trail](#4-audit-trail) · [5 FIC Act](#5-fic-act-what-the-module-supports-and-what-it-does-not) · [6 Tax and VAT records](#6-tax-and-vat-records) · [7 POPIA](#7-popia) · [8 Retention](#8-retention) · [9 Data subject requests](#9-data-subject-requests-and-the-immutable-records) · [10 Security measures and gaps](#10-security-measures-and-known-gaps) · [11 Incidents](#11-security-incident-steps) · [12 Open items](#12-open-items-for-the-practice) · [Sources](#sources)

---

## 1. Who is responsible for what

| Party | Role | Notes |
|---|---|---|
| **The practice** (a tenant) | Responsible party for its clients' personal information; accountable institution under the FIC Act if it is one | **Practice to confirm** whether it is an accountable institution. Schedule 1 of the FIC Act lists the services that make a business one; an accounting practice is not automatically one, but providing certain trust or company-related services can make it a trust and company service provider |
| **The platform operator** | Operator processing on the practice's behalf | An operator agreement should exist between the platform operator and each practice. **Practice to confirm** |
| **The practice's client** | Data subject | Reaches their own data through the client portal only |
| **A person linked to a client** (a director, shareholder, trustee) | Data subject who is **not** a user and has no portal access | The module stores only their **name** and their PEP status. No ID number is kept in the links or PEP checks |

The module records the compliance officer by name and optional user (`acc_risk_settings`) and whether the practice has confirmed it is an accountable institution (`acc_fica_settings`). It does not decide either.

## 2. Data inventory

| Data | Where | Why it is held | Who sees it in the staff app | On the client portal? |
|---|---|---|---|---|
| Client identity and contact details | `acc_clients` | Running the client relationship | `ACCOUNTANT_CLIENT_READ`, for clients they may see | The client's own summary |
| FICA identity and verification documents | `acc_fica_documents` and the document store | FICA customer due diligence | `ACCOUNTANT_FICA_READ` | The client's own documents (list, upload, download) |
| FICA risk profile: business type, country, purpose, source of funds, screening note | `acc_fica_profiles`, `acc_fica_profile_events` | Risk-based approach | `ACCOUNTANT_FICA_PROFILE_READ` | **No** |
| **PEP status of linked people** | `acc_fica_person_checks` | Enhanced due diligence for politically exposed persons | `ACCOUNTANT_FICA_PROFILE_READ` | **No** |
| Ownership and director links (names, percentages) | `acc_client_links` | Beneficial ownership | `ACCOUNTANT_CLIENT_READ` (a holder the caller cannot see is masked) | No |
| Risk suggestions and recorded assessments | `acc_risk_assessments` | Evidence of the risk assessment performed and the rules used | `ACCOUNTANT_FICA_PROFILE_READ` for PEP and country factors; the rest by client access | **No** |
| Risk rules and the high-risk country list | `acc_risk_rule_*` | The practice's approved methodology | `ACCOUNTANT_FICA_PROFILE_READ` | No |
| Fee notes, payments, tax invoices, credit notes | `acc_fee_notes`, `acc_payments_received`, `acc_tax_documents` | Billing and VAT | `ACCOUNTANT_FINANCE_READ` | Fee notes yes; tax invoices **no** |
| Client journals, chart of accounts, trial balance | `prac_journals`, `acc_coa_accounts` | The client's books | `ACCOUNTANT_FINANCE_READ` | No |
| Workpapers (files and audit log) | `acc_workpaper_*` and the document store | Evidence of work done | `ACCOUNTANT_WORKPAPER_READ` | No |
| Time and staff workload | `acc_time_entries` | Billing and capacity | `ACCOUNTANT_CLIENT_READ`; practice totals `ACCOUNTANT_PRACTICE_READ` | No |
| Staff usage counts | `acc_usage_snapshots` | Capacity and future pricing | `ACCOUNTANT_PRACTICE_MANAGE`; counts only, no individuals | No |
| Portal user accounts | portal identity tables, `acc_portal_access_grants` | Client login | `ACCOUNTANT_CLIENT_READ`, manage `ACCOUNTANT_PORTAL_MANAGE` | The user's own |

**Special care.** PEP status may not fall within the categories POPIA lists as special personal information, but it is an assertion about a named person's public role and is treated as sensitive here: a separate permission, no portal exposure, history kept, and masking in suggestions for callers without the permission. **Practice to confirm** the classification and retention rule with its information officer.

## 3. Access control

Summarised from [05-PERMISSIONS-AND-ACCESS.md](05-PERMISSIONS-AND-ACCESS.md).

1. **Tenant isolation**: every query filters on the practice's tenant id, taken from the authenticated session, never from the request.
2. **Client access**: staff see only the clients assigned to them unless they hold `ACCOUNTANT_ALL_CLIENTS`. This applies to every `/clients/{id}/...` URL and to lists.
3. **Permission per area**: reading clients, FICA documents, FICA profiles, finance, practice figures and workpapers are separate permissions.
4. **Sensitive actions are partner-level**: closing and reopening months, approving tax and risk rules, issuing tax invoices, signing off. Administrators do not hold them by default.
5. **No self-approval**: preparers cannot review or sign off, proposers cannot approve rules, journal preparers cannot post.
6. **Practice-wide trends** go only to people who see all clients; everyone else gets none. The usage report needs `ACCOUNTANT_PRACTICE_MANAGE` and holds counts only.
7. **Portal**: separate login, per-client grants, every read scoped to the grant's tenant and client, rate-limited registration and login.

## 4. Audit trail

Every row below is written by the application, never edited, and carries who and when.

| What | Table | Records |
|---|---|---|
| Client lifecycle moves | `acc_client_lifecycle_events` | from, to, reason, whether overridden, what was outstanding |
| Financial year transitions | `acc_engagement_events` | each transition, reopen reasons |
| Client month close and reopen | `acc_period_events` | reason |
| Workpaper actions | `acc_workpaper_audit` | what changed, reason, "same person, no one else available" |
| FICA profile changes, PEP checks, reviews | `acc_fica_profile_events` | each change |
| Tax rule approvals | `acc_tax_rule_events`, plus reviewer name, registration number, reference on the set | proposal, submission, approval, rejection |
| Risk rule approvals | `acc_risk_rule_events`, plus the officer's name on the set | same |
| Recorded risk assessments | `acc_risk_assessments` | score, factors, rating then, rule version; **immutable by trigger** |
| Issued tax invoices and credit notes | `acc_tax_documents`, `_lines` | **immutable by trigger** |
| VAT registration confirmation | `acc_billing_settings` | who confirmed, when, how (note) |
| Accountable-institution confirmation | `acc_fica_settings` | who, when, note |
| Ledger postings and failures | `acc_journal_entries`, `acc_posting_failures` | one posting per event; failures with a reason |
| Daily practice figures | `acc_attention_snapshots`, `acc_usage_snapshots` | counts per day |

**Log lines** (server log, not a table): a reopened month or year is logged at WARN, as is a one-person sign-off. See [08-OPERATIONS-RUNBOOK.md](08-OPERATIONS-RUNBOOK.md#5-monitoring-and-log-lines-to-know). Logs are not a substitute for the tables above.

**Gap:** the module does not log *reads* of sensitive data (who opened a client's FICA profile or PEP checks). Access is controlled, not recorded. If the practice's policy requires a read audit, it needs to be built. See the open items.

## 5. FIC Act: what the module supports and what it does not

### 5.1 Supports

| Duty (summary) | How the module helps |
|---|---|
| Know your client: identify and verify | FICA documents with verification, expiry and reminders at 30, 7 and 1 days; a checklist of documents by client type |
| Beneficial ownership | Ownership and director links with percentages and a check that holdings do not exceed 100%; a risk factor when a verified ownership document is missing |
| Risk-based approach | A structured profile, PEP checks per linked person, a suggested rating with reasons, and **versioned risk rules with an approval history and a named compliance officer** |
| Politically exposed persons | Per-person status, how and when it was checked, a note on the position; a **foreign PEP is flagged high** and a domestic PEP or associate is flagged for individual assessment |
| Ongoing review | Next-review date (default 12 months, a management default to confirm), overdue review flag |
| Record of what was done | Immutable recorded assessments that keep the rule version used; events for every profile change |
| Record keeping | Nothing is deleted automatically (section 8) |

### 5.2 Does not do

- **It does not report** to the Financial Intelligence Centre: no suspicious or unusual transaction reports, no cash threshold reports, no registration or goAML integration.
- **It does not screen** names against PEP lists, sanctions lists or adverse media. A person records the result of screening done elsewhere.
- **It is not a Risk Management and Compliance Programme.** An accountable institution must have one; this module provides a place to keep the client-level evidence it refers to.
- **It does not know the practice's methodology.** The built-in weights are management defaults, **not a FICA methodology**, and they are labelled "not approved" until a compliance officer approves a set. **A Low suggestion is not a clearance.**
- **It keeps no list of high-risk countries.** The list is for the compliance officer to set as part of an approved version.
- **It does not decide whether the practice is an accountable institution.** It records the practice's own confirmation, and nothing changes in either state.

## 6. Tax and VAT records

- **Tax Administration Act, section 29**: records must be kept for five years from the date of the return submission, or from the end of the tax period where no return is required, and for longer while an audit, objection or appeal is open. The practice's own workpapers and fee notes sit under this for its own tax affairs; its clients' records are the clients' duty, but a practice that keeps them for the client should agree the period in the engagement letter. **Practice to confirm.**
- **Deadlines**: the module records and reminds only; nothing is filed with SARS. The built-in deadline rules are **not approved by a tax practitioner** and must not be relied on as certified. Approval is recorded with the practitioner's name, registration number, the date and the legislative reference (section 7 of [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md#7-tax-rule-versions)).
- **VAT invoices**: off by default. Switching on needs a confirmation that the practice is VAT registered, a valid VAT number, an **approved and in-force** `VAT_INVOICE` rule set, and the switch. The field list the validator uses is a reading of the VAT Act and **must be confirmed by the approving practitioner**. Issued documents are immutable and numbered without gaps; a correction is a credit note. A credit note is **not yet posted to the ledger**.

## 7. POPIA

| Principle (summary) | How the module meets it, and where it does not |
|---|---|
| Accountability and processing limitation | Data held is limited to what the screens need. Names only for people who are not clients; no ID numbers in links or PEP checks |
| Purpose specification | Each table has a stated purpose (section 2) |
| Further processing | Usage metering counts; it does not read content. Nothing is sent to an AI service or OCR provider: the checklist matches by file name only |
| Information quality | Staff enter and correct data; every profile change is an event |
| Openness | The practice must tell its clients what it collects. **Practice to confirm** a privacy notice, including that PEP and risk assessments are held |
| Security safeguards | Section 10 |
| Data subject participation | Section 9 |
| Retention | Section 8 |
| Cross-border transfer | The document store and database location decide this. **Practice to confirm** where production data and documents are stored, and that the operator agreement covers it |

## 8. Retention

**Nothing in the module deletes personal or regulated data automatically.** No retention rule is configured. Until the practice agrees one, keep everything.

| Record | Starting point | Period to apply | Basis |
|---|---|---|---|
| FICA identity and relationship records | The date the business relationship is terminated (`CLOSED` in the lifecycle) | At least five years | FIC Act section 23 |
| Transaction records | The date the transaction is concluded | At least five years | FIC Act section 23 |
| Tax records and supporting documents | Date of return submission, or end of the tax period | Five years, longer if under audit or dispute | Tax Administration Act sections 29 and 32 |
| Recorded risk assessments, PEP checks and profile history | When the business relationship ends | **Practice to confirm**; align with the FICA records they support | Practice policy |
| Workpapers | **Practice to confirm** | **Practice to confirm** | Professional body rules, engagement letter |
| Portal accounts | Revocation of the last grant | **Practice to confirm** | Practice policy |

Other statutes (company law, professional body rules, the VAT Act's own record rules) may set longer periods for some records. **Practice to confirm** the longest applicable period for each record type and write it into a retention schedule. The module's **closed** lifecycle stage and its event timestamps give the starting dates.

## 9. Data subject requests and the immutable records

| Request | What can be done |
|---|---|
| Access to personal information | Staff with the relevant read permissions can retrieve a client's record, documents and (with `FICA_PROFILE_READ`) the profile and PEP checks. There is no one-click export |
| Correction | Profile, PEP checks and client details are editable; each change is an event. **Recorded risk assessments, issued tax invoices and credit notes cannot be edited** (database triggers). A wrong assessment is superseded by recording a new one; a wrong invoice by a credit note |
| Deletion / destruction | **Limited by design.** Records inside a statutory retention period must be kept. After the period, a client with a recorded risk assessment **cannot be hard-deleted**, because the assessment cannot be deleted by the cascade. Clients are closed or soft-deleted. If true destruction is required after retention, it is a **reviewed, manual database operation** that must disable and re-enable the immutability trigger deliberately, be logged outside the application, and be approved by the practice's information officer. No tool for it exists |
| Objection / restriction | Close the client (hides it from active lists, deadlines, billing runs) |

## 10. Security measures and known gaps

| Measure | State |
|---|---|
| Authentication | JWT bearer tokens; portal users have a separate login and authority |
| Authorisation | Section 3; enforced server-side |
| Tenant isolation | Application-enforced; **no database row-level security** |
| Rate limiting | Portal registration (5 per hour) and login (10 per 10 minutes) |
| Immutability | Database triggers on issued tax documents and recorded assessments |
| Input validation | Rules classes validate lengths, formats and ranges (for example reason lengths, percentages, VAT number format) |
| **Document encryption at rest** | The development start-up log reads `[DocumentStore] provider=database encryption=off`. **Practice to confirm** the production provider and that encryption is on for FICA documents and workpapers |
| **Read auditing of sensitive data** | **Not built** (section 4) |
| **Scheduled jobs without a lock** | Duplicate reminder emails if more than one instance runs (not a data-protection fault, but a reliability one) |
| PEP and risk data in logs | Not logged; the audit events live in tables |
| Backups | Practice and operator responsibility; see the runbook |

## 11. Security incident steps

1. **Contain**: revoke the affected user's sessions and portal grants; rotate credentials.
2. **Establish scope** from the event tables (section 4) and the server log: which tenant, which clients, which data.
3. **Notify**: where personal information has been compromised, POPIA requires the responsible party to notify the Information Regulator and the affected data subjects as soon as reasonably possible. The practice is the responsible party and decides, with its information officer; the platform operator must tell the practice without delay. **Practice to confirm** the contact points and who signs.
4. **Preserve** logs and the immutable tables as evidence; do not edit or delete rows.
5. **Review**: which permission or role allowed it; adjust the role templates and, if needed, build the read audit.

## 12. Open items for the practice

| Item | Needed from |
|---|---|
| Is the practice an accountable institution, and under which Schedule 1 item? | Practice and legal adviser |
| Name the compliance officer; approve the risk weights and country list | Practice |
| Retention schedule per record type | Information officer |
| PEP data classification, retention and privacy notice wording | Information officer |
| Operator agreement with the platform operator; data location and cross-border position | Practice and operator |
| Production document store provider and encryption | Operator |
| Whether a read audit of FICA profiles and PEP checks is required | Compliance officer |
| Named tax practitioner and approval of deadline and VAT invoice rules | Practice |

## Sources

- Financial Intelligence Centre Act 38 of 2001, section 23 (period for which records must be kept): five years from termination of the business relationship, or from conclusion of a transaction. https://source.acts.co.za/financial-intelligence-centre-act-2001/23__period_for_which_records_must_be_kept.php
- Tax Administration Act 28 of 2011, section 29 (duty to keep records) and SARS record keeping guidance: five years from submission of the return or end of the tax period, longer under audit or dispute. https://www.sars.gov.za/types-of-tax/record-keeping/ and https://shop.acts.co.za/tax-administration-act-2011/29__duty_to_keep_records.php
- FIC Act Schedule 1 and accountants: accounting practices are not automatically accountable institutions; trust and company service provider activity (item 2) can make them one. https://www.accountingweekly.com/practice-management/accountants-as-accountable-institutions-what-you-need-to-know
- The FIC Act, TAA and POPIA texts and the Information Regulator's guidance are the authority; the summaries above are not.
