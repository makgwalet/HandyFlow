# Legal Compliance — Chunk 4: control testing, assurance and findings

## What it does
- **Control tests** (`/api/v1/legalcompliance/control-tests`): schedule → start → save progress → attach evidence → submit → reviewer approves or returns. Test types: scheduled, ad hoc, retest. One open test per control (partial unique index).
- **Effectiveness is set only by an approved test.** Tester and reviewer must differ (unconditional 403). A pass still needs a sample, notes (15+ chars) and at least one evidence file.
- **Evidence** is uploaded via the shared evidence API (`sourceModule=legalcompliance`, `relatedEntityType=CONTROL_TEST`). A snapshot is taken at submission; approval returns 409 `EVIDENCE_REMOVED` if live evidence is fewer than the snapshot.
- **Findings** (`/api/v1/legalcompliance/findings`): raised automatically on approval of a PARTIAL (MEDIUM) or FAIL (HIGH) test, idempotent per test, owned by the control owner, due in 14/30/60/90 days by severity. Flow: plan remediation → resolve → verifier closes or sends back. Closing needs a different person than the resolver and a completed, passing RETEST of the same control reviewed after the finding was raised.
- **Coverage** now counts a control as effective only if its last approved test is a pass and `next_test_due` has not passed. A material control edit resets effectiveness.
- **Scheduler** 06:58 daily: controls due for test, overdue findings.
- **UI**: new Control Testing and Findings tabs; Controls tab shows last/next test and "Effective — test overdue".

## Files that replace chunk 3 versions
`Control.java`, `ControlRepository.java`, `GrcDtos.java`, `CoverageService.java`, `NotificationType.java` (cumulative), `LegalCompliancePage.tsx`, `ControlsTab.tsx`.

## Before merging
1. Confirm V287 follows V286 on your branch.
2. Grant `LEGALCOMPLIANCE_CONTROL_TEST`, `_CONTROL_TEST_REVIEW`, `_FINDING_MANAGE`, `_FINDING_VERIFY` (migration grants ADMIN only).
3. The patched `NotificationType` is required by the scheduler.
4. **Java was not compiled** (Maven Central unreachable here). Run `mvn test`; 4 rules tests + 13 domain tests were written, not run. Frontend passes `tsc` and eslint for the files in this chunk (pre-existing unused-variable errors in other tabs are untouched).
5. Needs PostgreSQL integration tests for the open-test unique index and finding uniqueness.
6. The generic evidence endpoints only require authentication, so any user can detach evidence. Mitigated by the snapshot and re-check at approval, but worth tightening in the evidence module.

## Not covered
Evidence validity/expiry/retention/legal holds; sample-selection tooling; calendar integration for test dates; findings from audits and CAPA (Phase 3); reviewer assignment is advisory; control owner ≠ tester only behind `app.legalcompliance.sod.enforce`; default test intervals are defaults, not regulatory requirements; no service-level unit tests (domain and rules only).
