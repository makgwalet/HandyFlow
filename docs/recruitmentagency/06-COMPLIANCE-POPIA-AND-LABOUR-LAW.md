# Recruitment Agency: compliance (POPIA, employment law) and legal review notes

**This is a description of what the software does, not legal advice.** The rules below were built from public descriptions of the law as found during development. Items marked **REVIEW** must be checked by an employment lawyer or information officer before the agency relies on them.

## 1. Laws the module is designed around

| Law | What it asks of an agency | How the module supports it |
|---|---|---|
| Employment Services Act 4 of 2014 | Private employment agencies must be registered; no fees may be charged to work seekers | PEA registration number in Settings; role warning when missing; advert text shows it and states "we never charge candidates a fee"; the wording check blocks wording that charges candidates; **no candidate fee exists anywhere in the module** |
| Employment Equity Act 55 of 1998 | No unfair discrimination; lawful affirmative action for designated groups under an equity plan; inherent job requirements; limits on medical and HIV testing | Wording check (section 3); fair-hiring section on the role; suggested inclusive wording; no protected attributes held on candidates |
| Basic Conditions of Employment Act 75 of 1997 | Ordinary hours, overtime, Sunday and public-holiday pay | Temp staffing: 45-hour weekly threshold, overtime multiplier, Sunday and public-holiday multipliers, built-in holiday calendar (see section 4) |
| Protection of Personal Information Act 4 of 2013 (POPIA) | Lawful processing, purpose limitation, minimality, consent, retention limits, security, data-subject rights, operator duties | Consent records, minimal data, CV access trail, erasure workflow, data download, do-not-contact, portal isolation (section 2) |
| Labour Relations Act s198 (temporary employment services) | TES and client share responsibilities for temps; deemed employment after 3 months for earners under the threshold | **Not enforced by the module.** See section 5 |
| Electronic Communications and Transactions Act / consumer rules | Valid electronic communication, marketing consent | Interview emails and texts are transactional and sent only by recruiter action or schedule for booked interviews; no bulk marketing is built |

## 2. POPIA: how the principles are met

| POPIA principle | Control | Where |
|---|---|---|
| Accountability / operator | The agency is the responsible party for its candidates; HandyFlow is the operator. Tenant isolation separates agencies | `05-SECURITY-AND-PERMISSIONS.md` |
| Processing limitation | Consent recorded per purpose (keep details, send to clients), source, date, expiry, wording version; never edited, only withdrawn | `reca_candidate_consents` |
| Purpose specification | Two purposes only; submission to a client needs the second | `RecAgencyConsentRules` |
| Further processing | Submission evidence freezes what was shared and under which consent | placement columns |
| Information quality | Candidate can correct their own details in the portal | Phase 6i |
| Minimality | ID number, date of birth, race, gender, marital status are **not collected**; CV reader never suggests them | candidate model, `RecAgencyCvReader` |
| Openness | Candidate sees what is held, consents and applications as plain statuses; data download | candidate portal |
| Security safeguards | Permissions with a sensitivity label, CV trail, tenant scoping, rate limits, defused CSV, scoped downloads | see security doc |
| Data-subject participation | Withdraw consent, download data, request erasure; agency completes or refuses with a reason the candidate sees | Phase 2A, 4 |
| Retention | Consent expires (default 24 months, max 60); dashboard lists consents ending within 30 days. **No automatic deletion at expiry** (a gap, see section 6) | `RecAgencyConsentRules` |

### Consent statement
Stored as `RecAgencyConsentRules.STATEMENT`, version `2026-12a`. **REVIEW**: the wording must be approved by the agency's information officer; changing it requires changing the version so records show which text each person saw.

### What erasure removes and keeps
Removes: name, contact details, skills, notes, CV, portal login, interview notes and location, message log, assessment provider/notes/score/result/file, interview ratings and scores, feedback comments and ratings. Keeps: dates, kinds, stages, invoice and placement rows (shown as "Erased candidate"/"Removed candidate") so accounting and reports stay whole. **REVIEW**: whether keeping those rows is a justified retention for accounting purposes. Backups and other modules are not searched.

### Information that is sensitive
Background checks, medical and criminal checks are "special personal information". They are stored only as an assessment record (result and optional file); reading needs `RECRUITMENTAGENCY_CANDIDATE_READ`. **REVIEW**: the agency needs a lawful basis for processing criminal-record and medical information (for example the candidate's explicit consent and relevance to the role); the module records the check but does not collect a separate consent for it.

## 3. Advert and role wording check

Implemented in `RecAgencyAdvertRules`. It is a word-and-field checker with two levels.

| Level | Examples | Effect |
|---|---|---|
| Blocking (may be unlawful) | Only affirmative-action candidates; naming a race; gender; age limits; marital status; pregnancy; religion; HIV; "able-bodied"; fees charged to candidates | Role is not saved unless the person ticks that they have checked it; who confirmed and when is stored. Quick create/edit refuse flagged text |
| Warning | Age hints ("young", "energetic"), gendered job titles, fitness wording, "citizens only", "native speakers", asking for ID numbers | Shown with an explanation; saving is allowed |

Limits: other languages, creative phrasing and context are missed; harmless wording is sometimes flagged (hence the confirm tick). Whether an equity preference is lawful depends on the client's own equity plan and sector, which the module does not know. **REVIEW**: have an employment lawyer review the rule list and the suggested equity and inherent-requirement wording.

## 4. Temp pay rules (BCEA) — **REVIEW before use with real payroll**

| Rule in the module | Basis | Note |
|---|---|---|
| Overtime after 45 hours a week (default), multiplier default 1.5 | BCEA ordinary weekly limit and overtime rate | Configurable per assignment |
| Sunday multiplier default 1.5, public holiday default 2 | BCEA s16 and s17 | The BCEA has exceptions (people who ordinarily work Sundays are paid differently); the module leaves it to the agency to set the multiplier |
| Sunday and holiday hours do not count towards the weekly overtime threshold | Design choice (the premium already pays for them) | **REVIEW**: confirm this matches the contract and any bargaining council agreement |
| Built-in public holiday calendar | Public Holidays Act | One-off declared holidays need the per-day tick |
| Minimum wage | National minimum wage | **Not checked.** The assignment form reminds the recruiter |
| Pay shown is gross before PAYE, UIF, SDL | | Payroll export is a report, not payroll |
| Not covered | Night-shift allowance, standby pay, meal intervals, rest periods, annual leave accrual, UIF/COIDA registration | |

## 5. Items the module does **not** handle (for the agency to cover outside)

- Section 198 LRA obligations, deemed employment after three months, parity of treatment for temps.
- Employment contracts between agency and temp, and between agency and client (agreements here record commercial terms and a signed copy, not the contract text).
- Right-to-work verification beyond recording the candidate's stated status; Department of Home Affairs permit rules.
- Employment equity reporting for the agency's own staff.
- Tax treatment of placement fees beyond VAT from `VatRateProvider`.
- Background-check provider integration (assessments record results; they do not order checks).
- Marketing consent for bulk mailing.

## 6. Known compliance gaps

| Gap | Impact | Suggested remedy |
|---|---|---|
| No automatic action when consent expires (only a dashboard list) | Details kept past expiry until someone acts | Scheduled expiry sweep that flags or restricts, then deletes after a retention period |
| Portal controllers lack the module guard (F13) | A client can reach its portal after the agency's module subscription ends | Add the guard or a tenant-module check on portal calls |
| Erasure does not cover backups or other modules | Residual copies | Document in the agency's POPIA manual; add backup retention limit |
| Special personal information has no dedicated consent capture | Lawful-basis risk for criminal/medical checks | Add a consent purpose for checks |
| Candidate email is the portal login and cannot be changed by the candidate | Stale logins | Agency edits after verification |
| No breach register or incident workflow | POPIA s22 notification | Out of module scope; agency procedure |
| Interview reply link is a bearer link | Anyone with the email can answer | Acceptable for a low-risk action; the answer changes nothing automatically, but **REVIEW** |

## 7. Evidence the agency can produce

| Question from a regulator or data subject | Where the answer is |
|---|---|
| Who consented, to what, when, under which wording? | Candidate page → Consent; `reca_candidate_consents` |
| What was sent to client X about candidate Y, and under which consent? | Placement row: consent, agreement, CV evidence ids, submitted by, submitted at |
| Who opened this CV? | Candidate page → CV access trail (Audit permission) |
| What do you hold on me? | Candidate portal → download my data; agency candidate page and History |
| Delete my data | Candidate portal request; agency Candidates → Erasure requests |
| Was this advert checked? | Role: confirmed by, confirmed at, flags |
| Who approved these temp hours and what was the client's answer? | Timesheet: approver, approved date, client response, comment, who and when |
