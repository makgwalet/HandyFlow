# Creative: test and acceptance plan

Written 2 December 2026. **None of the automated tests below has been run in the environment where Creative was written** (no Maven there). They were written to the project's conventions and checked for syntax only. Section 5 is the first thing to do.

## 1. What is automated today

230 test methods in 36 classes under `platform/src/test/java/za/co/handyflow/platform/creative`, plus role tests elsewhere. Frontend: no Creative-specific tests.

| Area | Test classes (methods) | What they pin |
|---|---|---|
| Status | `CreJobStatusRulesTest` (5), `CreativeServiceStatusTest` (9), `CreJobClearFieldsTest` (3) | Allowed moves, 409 on invalid, audit, clearing fields |
| Isolation | `CreativeServiceProofOwnershipTest` (5) | A proof must belong to the job and tenant |
| Files | `CreativeFileRulesTest` (8), `CreativeServiceFileStorageTest` (10) | Types, signatures, size, content type, cleanup on failure |
| Escaping | `CreativeServiceEscapingTest` (4) | HTML escaping in emails |
| Quote and invoice | `CreativeServiceQuoteTest` (12) | One quote per job, customer rules, invoice percentages, INVOICED |
| Enquiries, briefs | `CreBriefAndEnquiryRulesTest` (4), `CreativeEnquiryServiceTest` (6), `CreativeBriefServiceTest` (3) | State moves, completeness, audit |
| Plan | `CrePlanRules` via `CreativePlanServiceTest` (9) | Milestone and task rules, closed jobs |
| Templates | `CreTemplateRulesTest` (5), `CreativeTemplateServiceTest` (5) | Apply, save, limits |
| Workload | `CreCapacityRulesTest` (5), `CreativeCapacityServiceTest` (2) | Weeks, late, over capacity |
| Costing | `CreCostingRulesTest` (7), `CreativeCostingServiceTest` (10) | Rates, margin, budget, money hidden, closed |
| Freelancers | `CreFreelancerRulesTest` (6), `CreativeFreelancerServiceTest` (10) | Units, exchange, approve, reopen, totals, documents |
| Profitability | `CreProfitRulesTest` (7), `CreativeProfitabilityServiceTest` (6), `CreativeOverviewServiceTest` (1) | Grouping, loss flag, no-rate hours, caps |
| Revisions, scope | `CreScopeRulesTest` (5), `CreativeScopeServiceTest` (7) | Rounds, allowance, decisions |
| Assets | `CreAssetRulesTest` (5), `CreativeAssetServiceTest` (12) | Versions, kind mismatch, search |
| Delivery | `CreDeliveryRulesTest` (4), `CreativeDeliveryServiceTest` (10) | Expiry, revoke, extend, token handling |
| Certificate | `CreCertificateRulesTest` (7), `CreativePdfGeneratorCertificateTest` (4) | Verified, warning, not available |
| Client page | `CrePortalRulesTest` (4), `CreativePortalServiceTest` (10) | Link lifecycle, what the client sees, approve rules, isolation |
| Retainers | `CreRetainerRulesTest` (9), `CreativeRetainerServiceTest` (8) | Months, overage, once per month |
| Permissions | `CreativeAuthorityMatrixTest` (3) | Every produce or client method also accepts MANAGE |
| Platform | `ControllerAccessCoverageTest`, `AuthorityCatalogueCoverageTest`, `PermissionConsistencyTest` | Controllers have `@PreAuthorize`; permissions inserted with full metadata |
| Roles | `RoleTemplateRulesTest`, `RoleServiceStartingRolesTest`, `RoleAdminServiceTest` | Starting roles and role admin |

## 2. What is not automated (gaps)

| Gap | Risk | Suggested test |
|---|---|---|
| Database migrations | A migration may fail or clash | Run V35 to V1043 on a scratch database; check constraints with insert tests |
| Repository queries (JPQL) | Typos found only at startup | A `@DataJpaTest` per repository with the aggregate queries (`approvedCostByJob`, time totals, `findForReport`) |
| Controllers end to end | Wiring, JSON shapes, status codes | `@WebMvcTest` or MockMvc for the money-hiding response, public links, errors |
| Approvals engine round trip | Approve/reject flows | An integration test with the engine |
| Invoicing round trip | Quote and invoice facade calls | An integration test against Invoicing |
| Frontend | Screens untested | Component tests for the Costing tab (money hidden) and Client page; one Playwright run through section 4 |
| Scheduler | Reminders | A test that calls the sweep with fixture proofs |
| Concurrency | Duplicate numbers | A two-thread test for proof version and retainer month |
| Performance | Large jobs, 2 000-job reports | Seed 5 000 jobs and time the report |
| Accessibility | Public pages | Keyboard and screen-reader pass on the three public pages |

## 3. Test data

Create a scratch company with: one ADMIN; users with roles PRODUCER, CLIENT-SERVICE, FINANCE and one with only CREATIVE_READ; two CRM customers (Acme, Beta); a second company with its own job (for isolation checks); module `creative` and `invoicing` on; a mail catcher.

## 4. Acceptance scripts (manual)

Exact values to key in, expected figures and the attachment files are in [Test data](CREATIVE-TEST-DATA.md). The steps below are the outline; the data page is the detail and has a run order.

Each script lists steps and what must happen. Mark pass or fail and note the date and tester.

### A. Enquiry to job
1. As CLIENT-SERVICE, add an enquiry for Acme. **Expect** it in the list as NEW.
2. Convert it. **Expect** a job in BRIEFING with Acme linked and the message carried over; the enquiry shows CONVERTED with the job.
3. Try to mark it lost. **Expect** refusal.
4. Create another enquiry, mark lost with a reason, reopen. **Expect** NEW again.

### B. Brief and plan
1. Save a brief with only objectives. **Expect** "missing: audience, deliverables"; work still allowed.
2. Add a milestone "Concepts" and two tasks. Complete one task, try to complete the milestone. **Expect** refusal until both are done.
3. Save the plan as a template; add the template to a second job with a start date. **Expect** tasks with due dates offset from the start; milestone created; nobody assigned.

### C. Quote and invoice
1. As FINANCE, create a quote on the job. **Expect** a DRAFT quote in Invoicing and the quoted amount.
2. Try to invoice. **Expect** refusal (not accepted).
3. Send and accept the quote in Invoicing. Invoice 30 %. **Expect** a draft invoice and 70 % remaining. Invoice the rest.
4. Deliver the job (after approval, script D). **Expect** INVOICED.
5. As a user without CREATIVE_FINANCE or MANAGE, try to create a quote. **Expect** 403.

### D. Proof and approval
1. As PRODUCER, upload a PNG proof. **Expect** version 1 and job AWAITING_APPROVAL.
2. Upload an SVG. **Expect** refusal. Upload a .png that is really text. **Expect** refusal.
3. As CLIENT-SERVICE, add one approver, send. **Expect** an email with a link.
4. Open the link in a private window, pin a comment, approve. **Expect** job APPROVED, certificate downloadable with VERIFIED.
5. Repeat with two sequential approvers. **Expect** the second is asked only after the first approves.
6. Ask for changes on another proof. **Expect** job moves to revision.
7. Cancel the job, then use the old emailed link. **Expect** (known gap) the client can still act; record the result.

### E. Time, cost, freelancers, margin
1. As PRODUCER, log 4 h with no default rate. **Expect** hours counted, "hours with no rate".
2. As FINANCE, set the default rate to R500. Log 4 h. **Expect** cost R2 000; the first entry unchanged.
3. Add a cost R2 000. Add a freelancer at R300/hour, log 10 h, approve. **Expect** R3 000 freelancer cost. With a R25 000 quote: margin 25 000 − 2 000 − 2 000 − 3 000 = R18 000.
4. As PRODUCER, open Costing. **Expect** hours only, no money, no freelancer section.
5. Reopen the freelancer entry, change hours, approve. **Expect** cost follows.
6. Invoice and finish the job; try to add time. **Expect** `CREATIVE_COSTING_CLOSED`.
7. Freelancer in USD with no exchange rate. **Expect** refusal.

### F. Revisions and scope
1. Revise the job three times against a 2-round allowance. **Expect** rounds 1 to 3, round 3 flagged over allowance, not blocked.
2. Propose a scope change R3 000; approve. **Expect** revenue rises by R3 000; the quote does not change.
3. Approve it again. **Expect** `CREATIVE_SCOPE_CHANGE_DECIDED`.

### G. Assets and delivery
1. Create an asset, add version 2. **Expect** both downloadable, version 1 unchanged.
2. Make a delivery package of one deliverable and one asset version, 7 days. **Expect** a link; open it in a private window; download both. **Expect** counts.
3. Extend, then withdraw; reopen the link. **Expect** 410 withdrawn.
4. Wait or set a past expiry. **Expect** 410 expired.
5. Alter one character of the token. **Expect** 404.

### H. Client page
1. Create the link with actions off. **Expect** the client sees progress, proofs, quote and invoice (non-draft), no costs, no staff names.
2. Try to approve from the page. **Expect** 403 (actions off). Turn actions on; approve a single-approver proof with a typed name. **Expect** success and an approved job.
3. New link. **Expect** the old address is 410.
4. Change the proof id in the address to another company's proof. **Expect** 404.

### I. Retainers
1. FINANCE creates a retainer for Acme (R10 000, 20 h, R500/h overage). Link an Acme job; try a Beta job. **Expect** refusal.
2. Log 26 h in last month on the linked job. Bill last month. **Expect** a draft invoice R10 000 + R3 000.
3. Bill again. **Expect** `CREATIVE_RETAINER_PERIOD_BILLED`. Bill the current month. **Expect** refusal (open).

### J. Reports
1. Report by client for the last 12 months. **Expect** totals equal the sum of rows; a job with hours but no rate shows in "hours with no rate"; a loss-making job flagged.
2. Export CSV; open in a spreadsheet. **Expect** no cell evaluates as a formula.
3. A reversed range. **Expect** 400.

### K. Roles
1. New company: **Expect** PRODUCER, CLIENT-SERVICE, FINANCE exist and nobody holds them.
2. Assign PRODUCER; try to create an enquiry. **Expect** 403. Assign CLIENT-SERVICE; try to upload a proof. **Expect** 403.
3. Clone, rename, delete a role; try deleting one held by a user. **Expect** refusal.

### L. Isolation (run for every new endpoint)
Take an id from company B and call the endpoint as company A with company A's job id. **Expect** 404.

## 5. First run: what to do now

1. Apply patches 0245 to 0270 in order. 2. from the `platform` folder, `mvn test -Dtest='Cre*Test,Creative*Test,Role*Test,ControllerAccessCoverageTest,AuthorityCatalogueCoverageTest,PermissionConsistencyTest'`; fix compile errors first (none of this code has been compiled). 3. Start the application on a scratch database so all migrations and JPQL are validated. 4. Frontend: `npm run build` and lint (the Creative files should add no new errors). 5. Run scripts A to L.

## 6. Exit criteria for go-live

- All automated tests pass; scripts A to L pass or have a recorded, accepted exception.
- The known gaps in [Security and privacy](CREATIVE-SECURITY-AND-PRIVACY.md), section 7, are accepted or fixed.
- A backup and restore of the database (including files) has been rehearsed.
- Roles are assigned and at least one finance user exists.

## 7. Regression checklist for changes

Run L for any new endpoint; re-run the matrix test for any permission change; re-run C and E for money changes; re-run D for approval changes; regenerate the endpoint and table pages.
