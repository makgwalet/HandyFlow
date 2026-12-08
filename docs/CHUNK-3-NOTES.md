# Legal Compliance — Chunk 3: Risk register, control catalogue, obligation ↔ risk ↔ control mapping

Migration **V286** (after V285 — confirm the Flyway number).

## What it does
- **Risk register**: 5x5 likelihood × impact, **inherent and residual** scores, fixed bands (1-4 Low, 5-9 Medium, 10-16 High, 17-25 Critical), per-tenant **appetite** (default 9) and **tolerance** (default 16), owner, review date, emerging flag, treatment plan (mitigate / transfer / avoid), time-limited **acceptance**, close/reopen with reasons, heat map (residual or inherent).
- **Assessments are append-only.** Reassessing supersedes the old row (kept in history). Each row stores its scores, ratings and the appetite/tolerance in force, so a past score is reproducible after settings change.
- **Rules enforced server-side**: residual ≤ inherent; rationale ≥ 15 chars; a risk above tolerance **cannot be accepted**; acceptance needs a reason and a future expiry; reassessing an accepted risk above tolerance, or planning treatment, withdraws the acceptance; expired acceptances lapse in the daily sweep (06:55), which also notifies tenant admins of overdue reviews.
- **Control catalogue**: preventive / detective / corrective, manual / automated / hybrid, frequency, owner, objective, procedure, expected evidence. DRAFT → ACTIVE needs objective, procedure, expected evidence and at least one link. A material edit resets the design assessment. Retiring needs a reason; links are kept.
- **Design assessment** (adequate / needs improvement / inadequate; a note is required unless adequate) is separate from operating effectiveness.
- **Operating effectiveness is NOT_TESTED and nothing in this chunk can change it.** Activating a control or rating its design never makes it "effective" (plan: *a control marked complete must not automatically be treated as effective*).
- **Many-to-many links** (one table, three types): risk↔obligation, risk↔control, control↔obligation. Every link/unlink is audited on both ends.
- **Coverage view**: obligations with no active control (UNCOVERED), with active but untested controls, or with effective controls; open risks with no active control; unlinked draft controls.
- New tabs: **Risk Register**, **Controls**. History for RISK / CONTROL entities is in the existing regulatory event log (`entityType` RISK, CONTROL, RISK_SETTINGS).

## Files that replace earlier ones (diff before overwriting)
`NotificationType` (cumulative: chunk 2's two constants + `LEGALCOMPLIANCE_RISK_REVIEW_OVERDUE`, `LEGALCOMPLIANCE_RISK_ACCEPTANCE_EXPIRED` — **required for the scheduler to compile**), `LegalCompliancePage.tsx` (cumulative: chunks 1-3 tabs).

## Before merging
1. Confirm V286 ordering; run on a copy. It creates a global sequence `legalcompliance_ref_seq` used for `RSK-00001` / `CTL-00001` references: **numbers are unique per tenant but not contiguous** (shared across tenants).
2. Grant the new permissions: `LEGALCOMPLIANCE_RISK_MANAGE`, `_RISK_ACCEPT` (also changes appetite/tolerance), `_CONTROL_MANAGE`, `_CONTROL_ASSESS`. ADMIN has all four.
3. `app.legalcompliance.sod.enforce=true` also blocks: accepting a risk you assessed; assessing the design of a control you own. Default off.
4. **Java has not been compiled** (Maven Central unreachable here). Frontend type-checks; remaining lint findings are `no-explicit-any`, as elsewhere in the module.
5. Needs PostgreSQL integration tests: supersede-then-insert ordering on `uq_lc_ra_one_current`, link uniqueness, acceptance lapse.

## Not covered (by design, for later chunks)
- **Control testing, tester/reviewer separation, findings and CAPA** — nothing sets operating effectiveness yet, so coverage will read "covered — untested" everywhere.
- **Evidence** — controls state expected evidence as text only; no linking to the EvidenceFacade yet.
- Residual score is the assessor's judgement; it is **not** derived from or checked against control results.
- No risk-to-obligation suggestions, no risk library, no KRI/trend charts, no bulk import.
- Links are not FK-enforced (three target tables); a soft-deleted obligation shows as "(removed)".
- Unlinking deletes the link row (the audit event remains).

## Tests
`RiskScoringRulesTest` (6), `RiskAndControlDomainTest` (12) — written but not run.
