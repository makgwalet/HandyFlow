# Legal Compliance — Chunk 2: Regulatory change management

Migration **V285** (follows chunk 1's V284 — confirm the Flyway number before merging).

## What it does
When a tenant-owned instrument gets a new CURRENT version, or its current version is repealed, the system compares old and new requirements **in the publish transaction**:

| Result | What happens |
|---|---|
| Unchanged | Approved decision is carried to the new requirement as a NEW assessment (old one superseded); any obligation is re-linked. No rework. |
| Amended / removed, and you have a stake (live obligation or approved decision) | An **impact** is raised with a due date (default 30 days, `app.legalcompliance.change.impact-days`). The old decision stays in force until it is resolved. |
| Added | An impact is raised so the new duty is not silently missed. |
| Decision awaiting approval on a changed/removed requirement | Rejected automatically with an explanatory note. (Unchanged: re-opened against the new requirement.) |

Resolution rules (server-enforced): ADDED → ACKNOWLEDGE only after the requirement is assessed; CHANGED → CONFIRM_APPLICABLE / NO_LONGER_APPLICABLE (15+ char justification) or ACKNOWLEDGE; REMOVED → RETIRE_OBLIGATION / KEEP_OBLIGATION (justification) or ACKNOWLEDGE (only if no live obligation). The change auto-closes when its last impact is resolved. Everything is written to the append-only regulatory event log.

Also: daily sweep at 06:50 (overdue / due-within-7-days notifications to tenant admins), impacts on the Calendar, new **Regulatory Changes** tab.

## Files that replace chunk 1 / repo files (diff before overwriting)
`RegulatoryLibraryService` (hooks + `saveAndFlush` of the published version), `ApplicabilityAssessment` (+`carryForward`), `RegulatoryObligation` (+`relinkRequirement`, `refreshFromRequirement`, `detachRequirement`), `NotificationType` (+2 constants — **required for the scheduler to compile**), `LegalComplianceCalendarService`, `LegalCompliancePage.tsx`, `RegulatoryRegisterTab.tsx`, `CalendarTab.tsx`, `LegalComplianceDashboard.tsx`.

## Before merging
1. Confirm V285 ordering; run migrations on a copy.
2. Grant `LEGALCOMPLIANCE_CHANGE_REVIEW` to the people who should resolve impacts (ADMIN has it).
3. **Java has not been compiled** (Maven Central unreachable here). Frontend was type-checked.
4. Needs PostgreSQL integration tests for: publish over a CURRENT version (unique-index flush order), carry-forward, resolve flows.
5. Config: `app.legalcompliance.change.impact-days` (30), `app.legalcompliance.change.due-soon-days` (7).

## Known limits / not covered
- **NO_LONGER_APPLICABLE needs approval**: until approved, the requirement has no approved decision and a linked obligation stays live. It is not retired automatically — retire it by hand once the exclusion is approved.
- Change detection runs only for tenant-owned instruments. Updates to the **platform catalogue** are not pushed to tenants (adopted copies are unaffected until the tenant publishes a new version).
- No bulk resolve; no diff viewer of old vs new wording (the summary lists which fields changed).
- Matching is by `previous_requirement_id`, then reference. A renumbered requirement with no link shows as removed + added.
- Detection is not retried: an error rolls back the publish, so nothing is published without its change record.

## Tests
`ChangeDetectionRulesTest` (8), `RegulatoryChangeDomainTest` (6).
