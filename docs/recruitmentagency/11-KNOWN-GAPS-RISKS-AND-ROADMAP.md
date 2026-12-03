# Recruitment Agency: known gaps, risks and roadmap

Everything the changelog says is "not covered", gathered in one place and ranked. Audit finding numbers (F1…F18) are from `RECRUITMENT-AGENCY-AUDIT-2026-12-02.md`.

## 1. Status of the audit findings

| # | Finding | State |
|---|---|---|
| F1 | Mixed `USER_*` authorities | **Fixed** (V1057) |
| F2 | No stage control on placements | **Fixed** |
| F3 | `markPlaced` unguarded | **Fixed** (row lock, once only, fee % stored) |
| F4 | Unsafe payments | **Fixed** (idempotency, limits, lock) |
| F5 | Ledger failures swallowed | **Fixed** (Phase 4: posting-problems queue) |
| F6 | No optimistic locking | **Fixed** on requisition, candidate, placement, invoice |
| F7 | Guarantee is a flag | **Mostly fixed**: credit notes, refunds, replacement search. Still no claim record with evidence or approval |
| F8 | Scheduler robustness | **Fixed** (lease, per-tenant transaction). Guarantee still counts from the placement date |
| F9 | Candidate privacy | **Mostly fixed**: consent, CV trail, erasure, minimal data. No duplicate detection; no automatic expiry action |
| F10 | Submission has no evidence | **Fixed** (consent, agreement, CV recorded). No client acknowledgement |
| F11 | Portal leaked notes | **Fixed** |
| F12 | Portal isolation | OK; portal now has feedback and timesheets |
| F13 | Portal controllers lack module guard | **Open** |
| F14 | Fees are one number | **Partly fixed**: agreements drive %, guarantee days and terms. No minimum fee, tiers, retained milestones, approval for off-terms fees |
| F15 | Own invoice table instead of shared Invoicing | **Open by design** (documented decision D4) |
| F16 | Module key and entitlement | Catalogue row added (V1058); key rename not done and not recommended |
| F17 | No tests | **Fixed in volume** (83 classes) but not yet run; see `10-TESTING-AND-QA.md` |
| F18 | No PEA/TES regulatory profile | **Partly**: registration number only; no certificate, expiry or alerts |

## 2. Open risks, ranked

| Rank | Risk | Why it matters | Remedy |
|---|---|---|---|
| 1 | **Backend code since 0320 has never been compiled or run in a full build** | A compile or test failure on first run is likely; schema/HQL errors only show at start-up | `mvn test`, then start against a test database, then the UAT script |
| 2 | No end-to-end testing of the screens | Layout or flow bugs | Click through the UAT script; add Playwright later |
| 3 | Pay and overtime rules are unreviewed | Underpaying or overbilling temps has legal and financial effect | Employment lawyer review of `06` section 4 |
| 4 | No minimum wage check | A pay rate below the legal minimum is accepted | Add a configurable minimum and warn/block |
| 5 | Portal works after module subscription ends (F13) | Free access to a lapsed customer's portal | Add module check to portal controllers |
| 6 | No automatic consent-expiry handling | POPIA retention | Expiry sweep (flag, restrict, delete after policy period) |
| 7 | Special personal information (criminal, medical checks) has no dedicated consent | Lawful-basis risk | New consent purpose, banner in the assessment form |
| 8 | Reports computed in memory | Slow for large agencies | Move sums to SQL when an agency exceeds a few thousand records |
| 9 | Interview reply link is a bearer link | Forwarded email lets someone else answer | Accept for now; optional second factor later |
| 10 | Skill matching still substring-based in best matches ("Java" matches "JavaScript") | Wrong matches | Use the same whole-skill keys as the pool filter |
| 11 | Scanned CVs cannot be read | Manual typing | OCR needs a library or service (not installed) |

## 3. Features not built

| Area | Not built | Notes |
|---|---|---|
| Sourcing | Public job board, job advertising to boards, candidate email alerts for new roles, duplicate candidate detection | Roles show only to invited candidates by decision D3 |
| Screening | Automated scoring, pre-screen questionnaires, sending tests to candidates, booking with a provider | Assessments record results only |
| Interviews | Calendar integration beyond `.ics`, panel scheduling, reading replies from a mailbox, WhatsApp | |
| Client | Client approval of a role before it opens, client request of a requisition in the portal, client viewing a CV in the portal | |
| Offers | Offer letters and acceptance tracking (a placement records an offered salary only) | |
| Commission | Consultant commission and targets | Audit engine 17 |
| Fees | Minimum fees, tiered fees, retained and milestone fees, approval for off-terms fees | |
| Billing | Reminders and dunning emails, dispute workflow, use of the shared Invoicing module | D4 |
| Temps | Minimum wage check, night allowance, standby, leave accrual, ACB bank file, tax calculation, client email on timesheet submit, reminder for unanswered weeks, GPS or clock-in | Payroll export is gross pay only |
| Analytics | Recruiter productivity, source ROI, profitability, forecasts | |
| Compliance | PEA certificate and expiry tracking, breach register, retention schedule automation | |
| AI | Governed AI features | Audit engine 25 |
| Users | Recruiter on a client is typed text, not a user picker; candidate cannot change login email | |
| History | Changes to candidate details are not logged as timeline events | Needs an audit table |
| Guarantee | End date counts from placement date, not the candidate's start date | |
| Stage history for applications | Only current stage, score, notes, rejection reason kept | |
| Closing sweep | When a role is filled, other open applications stay open until closed | |
| Mobile | No dedicated mobile views | |

## 4. Suggested next steps

1. **Stabilise**: apply patches, `mvn test`, fix failures, start against Postgres, run the UAT script, fix what it finds. *(Highest value.)*
2. **Legal review**: temp pay rules, consent statement, advert wording, special personal information.
3. **Close small open items**: portal module guard (F13), minimum wage check, whole-skill matching in best matches, consent-expiry sweep.
4. **Then choose**: the biggest functional gaps are fee rules (minimum, tiers), offers, commission and analytics. Pick by what agencies ask for first.
5. **Scale**: move reports to SQL; add integration tests with Testcontainers.

## 5. Parked decisions from the audit

| Question | Status |
|---|---|
| Temp staffing timing | Done (Phase 7) |
| Which portal first | Both built |
| Sourcing: own database vs job boards | Own database only |
| Pricing: templates vs configurable | Agreement-driven percentage; no templates |
| Module key rename to `RECRUITMENT_AGENCY` | Not done; entitlement is by `recruitmentagency` |
