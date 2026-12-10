# Auditor Practice — industry scan, data check and production check (2026-12-10)

Question asked: have we covered the features, are we collecting the data a firm needs, and is it ready for production, measured against competitors and the market?

**How reliable this is.** Competitor points come from vendor pages and trade press found on the date above, not from trials; vendors describe themselves favourably. Prices, tiers and plan limits were not checked and none are given. South African regulatory points are planning labels for counsel or the firm's technical partner to confirm; nothing here is a conformity claim. Items marked **(code)** were read in this repository today. Items marked **(not checked)** were not read, which is not the same as fine.

This builds on `05-MARKET-SCAN.md` (2026-12-09). Everything in that scan's matrix marked Missing has since been built except the items repeated below.

## 1. Short answer

- **Core audit workflow: covered.** Acceptance, independence, engagement letters, team, time and budget, materiality, risk, programme, account map, PBC and evidence, workpapers with review and lock, six sample methods, TB snapshots and lead schedule, flux, journal tests and whole-listing analysis, misstatements, representations, going concern and subsequent events, EQR, report approval, file assembly record, firm quality register, inspection summary, transparency report, group components, joint audits, confirmations (including an outside-party link), roll-forward, draft statements from the TB, and the client link, release and request bridge.
- **Not covered, and competitors or South African practice expect it:** a reportable-irregularity register, a management-letter and communications-with-governance register, an engagement-file export (archive pack), a real file lock after assembly with a log of post-assembly changes, an access log, client flags that drive other rules (public-interest or listed entity, reporting framework, year-end), and attachments that are stored files rather than free-text references.
- **Production:** the code is tenant-scoped and mostly status-guarded, but I could not run the Spring context, Modulith checks, endpoint-level tests or a load test, and several production controls (MFA for firm staff, backups, encryption, retention enforcement) are either platform-level and unverified here, or absent.

## 2. What competitors do now (as they describe it)

| Vendor | Recent direction | Where we stand |
|---|---|---|
| Caseware | Excel add-in and a rebuilt client request workflow inside its AI platform (Sept 2026); an engagement review agent that looks for inconsistencies and missing information across workpapers, checklists and statements (Nov 2026); group audit with central planning in one cloud engagement (Oct 2025); folder hierarchy up to 10 levels; support for short and long period engagements | Group components, review readiness counts and period handling exist; no Excel add-in; AI paused by you; no nested folders (we use a flat evidence index) |
| Wolters Kluwer CCH Axcess | General-ledger anomaly detection, journal entry testing and ratio analysis; Import Trial Balance, Roll Forward and Copy Engagement as APIs | Journal tests, whole-listing analysis, flux and roll-forward exist; no ratio analysis view; no public API for these |
| Draftworx (South Africa, Africa) | ISA audit working papers with IFRS and IFRS for SMEs statements, localised Companies Act text for several countries, per-client-file cloud pricing, an e-signature integration with SignFlow | Draft statements from the TB exist; no e-signatures; localised statement text is the firm's own |
| Fieldguide, Suralink, Inflo, MindBridge, AuditFile | See `05-MARKET-SCAN.md`; no new points found today | Unchanged |

Reading the market: the visible race is AI review and spreadsheet add-ins. The things every vendor has had for years and we now match are request lists, roll-forward, review and lock, sampling and journal tests. For a small or mid-size South African firm the better differentiators are local: IRBA rules, reportable irregularities, file assembly and retention, a client portal, and price per firm instead of per file.

## 3. South African points that touch the product (labels to confirm)

| Point | Source | What it implies | Status |
|---|---|---|---|
| IRBA Rule 4: final engagement file assembled within 60 calendar days of the report date; engagement documentation kept at least five years from the report date, or longer if other laws or firm policy say so; quality-management documentation kept at least five years. Effective for audits of periods beginning on or after 15 December 2024 | Gazette 49757, notice 512, 24 Nov 2023 | A due date for assembly and a minimum retention check | We record the assembly date and a retention date (code). **No 60-day due date, no overdue flag, no five-year check** |
| IRBA Rules 1 to 3 (responsibility for the quality-management system, engagement quality reviewers and others), effective for periods beginning on or after 15 December 2025 | same notice | Firm-level accountability and EQR scope records | Quality register and EQR exist (code); whether they capture what the rules need is for the firm's technical partner to confirm |
| Reportable irregularities (Auditing Profession Act s45): written report to the IRBA without delay; notify the entity's management board in writing within three days of sending; a second report within 30 days; the auditor cannot be removed until the second report goes in | Act s45 and IRBA notices | A register with the dates and a deadline tracker | **Not built** (searched the code: nothing) |
| NOCLAR provisions in the IRBA Code, effective 15 July 2017, sit alongside s45 | IRBA FAQ | Same register, separate category | **Not built** |
| SARS may ask for access to an audit file under its own guide | SARS guide on access to audit files | The firm must be able to produce the file and show what was given | **No file export, no access log** |
| POPIA security compromises: no reporting threshold; notify the Regulator through its eServices portal and the affected people; an operator must tell the responsible party | Information Regulator fact sheet, Aug 2025 | A firm needs an incident record and a way to list whose data an incident touched | **Not checked** whether the platform has an incident register; none exists in Auditor Practice |

## 4. Are we collecting the data a firm needs?

Tables read: `ap_clients`, `ap_engagements`, `ap_independence`, `ap_engagement_acceptance`, `ap_workpapers`, `ap_evidence`, `ap_file_assembly`, `ap_firms`, `ap_members` (code).

| Area | We hold | Missing (and why it matters) | Priority |
|---|---|---|---|
| Client | name, registration number, industry, status, notes; entities with type, country, currency, parent; contacts | **Public-interest or listed flag** (drives EQR, transparency report, tenure rules), **reporting framework** (IFRS, IFRS for SMEs, GRAP, other), **financial year-end**, **audit start year or first-year flag** (tenure; opening balances), **previous auditor** (opening balances, communication with the predecessor), tax and VAT numbers, physical address | High |
| Engagement | reference, client, entity, name, type, period, status, team, letters, budget, time | **Reporting framework and PIE flag per engagement** (copy from client but allow override), **report date** as a field the file-assembly deadline can read, **first-year engagement flag**, **fee basis and agreed fee** (partly in budget; check) | High |
| Staff | firm role, office, active | **Individual IRBA registration number**, **annual independence confirmation at firm level** (independence is per engagement today), training and CPD records (firm may keep these elsewhere) | Medium |
| Evidence | title, source, file name, **file reference as free text**, received date | **A stored file with a content hash and version** (the evidence module has hashing and versions; the firm side does not use it), who uploaded, scan status. Today a reference can point at nothing | High |
| Workpapers | status, preparer, reviewer, lock, body, caption, programme step, template version | Attachments, cross-references between workpapers, tick-mark legend per workpaper (tick marks exist elsewhere) | Medium |
| File assembly | assembled on, retention until, note, history | **Report date and due date**, who changed what after assembly and why, legal hold | High |
| Communications | none | **Management letter**, **communication with those charged with governance** (dates, matters, response), **control deficiencies** (the firm's own wording) | High |
| Irregularities | none | **Register with dates for the IRBA report, the notice to the board, and the second report** | High (South African) |
| Fraud and laws and regulations | programme and checklist text from the firm's own templates | Dedicated records for fraud-risk discussion, related parties, estimates, use of experts, IT general controls, reliance on internal audit and service organisations are **methodology content**, not tables: the firm writes them as templates. Keep them out of the schema unless a firm needs reporting across engagements | Low |
| Quality | risks, responses, checks, deficiencies, history | Root-cause fields and a monitoring-cycle plan (confirm against the standard with the firm) | Medium |
| People who acted | history tables store a user id | **A name beside the id** in every history view (already noted) | Medium |

## 5. Features still missing, in order of value

1. **Reportable irregularity and NOCLAR register** with deadlines (three days, 30 days) and a link to the engagement. South African, no global competitor does it. Small build.
2. **Assembly due date and retention check:** compute report date + 60 days; show overdue on the inspection summary; warn when the retention date is earlier than report date + five years (warn, not block: other rules or firm policy may differ). Small build.
3. **Client flags and framework fields** (public-interest or listed, framework, year-end, first year, previous auditor) with copy to the engagement. Small build, high effect: other rules can read them.
4. **Management letter and communications register** (matters, dates, responses, a finding that can be carried to next year). Medium.
5. **Engagement file export** (a zip with an index, workpapers, reports and the history) for archive, inspection and tax-authority requests, with a record of who exported and when. Medium to large; needs PDF rendering already used elsewhere on the platform.
6. **Real file lock after assembly** and a post-assembly change log (who, when, why). Most services already refuse edits once the engagement is completed (code: planning, PBC, samples, misstatements and others check status); the assembly record itself does not lock anything, and a reason-bearing log is missing. Medium.
7. **Stored evidence files with hash and version** using the evidence module through its facade. Needs a Modulith dependency decision (today `auditpractice` allows only `shared` and `billing`). Medium.
8. **Time and fee reporting** (budget against actual, CSV). Time entries and budget exist (0580); the report and export do not. Small. Invoicing stays out of scope unless you want it through Accounting (still your open question).
9. **E-signatures** on letters, representations and reports. Needs a named provider (Draftworx integrates one). Waiting on you.
10. **Ratio analysis view** from the TB snapshots (CCH Axcess has one). Small, uses data already held.
11. **Excel and Word add-in** and **iXBRL for CIPC.** Separate projects; iXBRL needs the taxonomy files.
12. **AI review and testing assistants.** Paused by you.

## 6. Production readiness

| Area | Finding | Evidence | Action |
|---|---|---|---|
| Tenant isolation | Every firm-side statement carries `tenant_id`; a test scans the files for it. Cross-tenant services (links, invites, releases, confirmation page) are excluded on purpose | code | Add an endpoint-level cross-tenant test (not run here) |
| Authorisation | Firm permissions READ, MANAGE, ADMIN. A `READ_ONLY_INSPECTOR` member role exists in the role list, but I found no code that restricts by it | code | Confirm inspector access works as intended and test it |
| Audit trail | Firm side keeps its own history tables per record type, but **does not call the platform `AuditTrailFacade`** (the business-side module does). There is **no record of who read or exported** a workpaper or file | code | Add an access log for workpapers, file views and exports; decide whether to feed the platform trail |
| Locking | Most services refuse edits once the engagement leaves its working statuses; workpapers lock after review; signed or issued records are not edited in place | code | See feature 6 |
| Retention | A date is stored; nothing alerts before it, blocks deletion of an assembled file, or supports a legal hold | code | Alert job and hold flag; confirm policy with the firm |
| Evidence integrity | Files are free-text references (see section 4) | code | Feature 7 |
| Paging and volume | I found no paging in firm-side services; journal and TB reads return whole sets. Fine for thousands of lines, untested for hundreds of thousands | code | Cap imports, add paging to journal and TB views, run a load test with a real ledger |
| Login and MFA | Platform MFA exists for platform admins; **I did not verify** MFA for firm staff or auditor portal users, or login rate limits (a shared `RateLimiter` exists and the confirmation code attempts are limited) | not checked | Verify, then decide whether MFA is required for firm staff |
| Encryption and backups | Platform-level, not visible from this module | not checked | Confirm with whoever runs the database and file store; a firm will ask |
| Data protection | No incident register, no data-subject export, no retention-based deletion for personal data in the client register | code | Raise with counsel: the firm is likely a responsible party for its clients' staff data and an operator in places |
| Email | Confirmation link emails are built; **no real send was run** | changelog | Send a real test through your provider |
| Tests | Rules classes have unit tests. Spring context, Modulith, bean names, permission consistency and `FindingExternalScopeTest` were **not run here**; your Maven run compiled and started the app | changelog | Run the full test suite and send failures |
| Operations | Scheduled jobs for overdue requests and retention alerts: not checked; metrics and alerts for this module: not checked | not checked | Add when the retention alert job is built |
| Server-side check on engagement ids | A finding shared to one engagement is not checked against the business's engagements; a bad id fails closed (nobody sees it) | 0632 notes | Add the check |

## 7. What I recommend building next (small, safe, off by default)

1. 0636 onward, in this order: **client and engagement flags** (3), **assembly due date and retention warning** (2), **reportable irregularity register** (1), **management letter and communications register** (4), **time and fee report with CSV** (8), **post-assembly change log and lock** (6), **access log** (production table), **engagement file export** (5), **stored evidence files** (7).
2. Before launch: your decisions on e-signatures, invoicing through Accounting, and whether MFA is mandatory for firm staff; counsel's view on POPIA roles and the retention rules; the full Maven test run; a load test with a real ledger.

## Sources

- Caseware: accountingweb.co.uk (Excel add-in and request workflow, 11 Sept 2026); itbrief.com.au (engagement review agent, 14 Nov 2026); accountingweb.co.uk and caseware.com news (group audit and central planning, Oct 2025); caseware.com docs, OnPoint Audit release notes 2026.
- Wolters Kluwer: wolterskluwer.com, "What is new with CCH Axcess Audit" (1 June 2026).
- Draftworx: draftworx.com features and country list; cfoclub.co.za; signiflow.com media page.
- IRBA: Gazette 49757, notice 512 (24 Nov 2023), Rule 4 and effective dates; IRBA FAQ on NOCLAR; IRBA notice on reportable irregularities (17 May 2021).
- Auditing Profession Act 26 of 2005, section 45 (acts.co.za).
- SARS: Guide on Access to Audit Files.
- Information Regulator: Fact Sheet on Handling of Security Compromises (19 Aug 2025).
