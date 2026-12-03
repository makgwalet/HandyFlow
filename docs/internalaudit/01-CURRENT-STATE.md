# Internal Audit: current state (verified from the repository, 2026-12-03)

This is a read-only survey of what the Internal Audit module does today, written before any upgrade work starts. It records what the code does, not what any design paper says it should do. Nothing here was run: the tests and screens were not executed for this survey. Where something was not checked, it says so.

## Size

| | |
|---|---|
| Backend | 173 files, about 9,200 lines, in `platform/.../internalaudit` (`api`, `application/internal`, `domain/model`, `domain/repository`, `dto`) |
| Endpoints | 118 across 17 controllers (see [03](03-ENDPOINTS-AND-PERMISSIONS.md)) |
| Tables | 34 `audit_*` tables, created from V273 to V550 (see below) |
| Front end | 57 files in `handyflow-web/src/pages/internal-audit`, about 5,200 lines of screens |
| Tests | about 234 backend test methods and about 145 front-end cases that mention Internal Audit |
| Scheduled jobs | 07:30 reminders and escalations, 02:30 monitoring run (both Africa/Johannesburg) |

## What it does

| Area | What exists |
|---|---|
| Universe | A tree of auditable areas: name, description, process area, GL account group, last audit date, active flag, parent, type, business owner, risk owner, review frequency (since 0386) |
| Risk assessment | Five 1 to 5 scores per area (inherent, control, historical findings, time since last audit, business and regulatory impact), summed with equal weight to a score of 5 to 25. The score bands are tenant settings. An auditor can override with a reason; the override approver is stored |
| Annual plan | A plan per year (DRAFT, APPROVED, ACTIVE, CLOSED) with plan entries; every change is recorded in a change history, with a reason once approved (since 0388) |
| Engagement | Status PLANNING, FIELDWORK, REPORTING, CLOSED. Planning fields (objectives, scope, criteria). Team roles: Head of Internal Audit, Audit Manager, Senior Auditor, Auditor, Audit Reviewer |
| Materiality | Engagement level, plus optional account or GL segment thresholds |
| Programme | A built-in library of IT, cyber, operational and compliance checks (`ControlLibrary`) and programme steps per engagement |
| Workpapers | Folders and files with versions. Review flow DRAFT, PREPARED, REVIEWED, SIGNED_OFF. Review notes that must be cleared before sign-off. Links to tests, exceptions and findings. Soft delete and restore |
| Sampling and testing | Sampling plans with reproducible selection (`SampleSelector`), sample items, tests, exceptions |
| Findings | Condition, criteria, consequence, root cause, recommendation, severity, owner, due date, management response (with position and a full history since 0389). Status OPEN, IN_PROGRESS, RESOLVED, CLOSED. Closed findings can be shared with the external Auditor module |
| Action plans | Several per finding. OPEN, COMPLETED, VALIDATED, CANCELLED. The owner of an action cannot validate it. The due date moves only through an approved extension request, which is counted (since 0390) |
| Remediation | A board over open actions, and reminders and escalation by the 07:30 job |
| Follow-up | Follow-up items linked to earlier findings |
| Reports | DRAFT, FACTUAL_REVIEW, READY, ISSUED, SUPERSEDED. Named reviewers and recipients. Issue goes through the approvals engine and the content is fingerprinted and frozen. A revision of an issued report is a new version. Amendments table. Findings and workpapers lock while the report is out for sign-off |
| Quality | Quality reviews with checks and a conclusion (REQUESTED, IN_PROGRESS, COMPLETED, CANCELLED) |
| Investigations | Case files. Two locks: the `AUDIT_INVESTIGATE` permission and a named seat on the case (LEAD, INVESTIGATOR, OBSERVER). Hash-chained log; evidence with transfer of custody |
| Monitoring | A daily run that raises alerts, including conflicting-permission (segregation) checks across users |
| Dashboards | Executive dashboard, trends from daily snapshots, risk heat map, engagement summary, "my tasks", committee report |
| Settings | Risk bands, escalation days, reminder days, engagement role list |

## Permissions in use

Five keys: `AUDIT_READ`, `AUDIT_MANAGE`, `AUDIT_ADMIN`, `AUDIT_INVESTIGATE`, `AUDIT_COMMITTEE_READ`. Endpoint counts are in [03](03-ENDPOINTS-AND-PERMISSIONS.md). Module access is checked with `FeatureGuard.requireModule("internal-audit")`. Engagement role assignments are used to find the Head of Internal Audit for report sign-off and reopening, and in quality reviews. They do not limit who can see or change an engagement: anyone holding `AUDIT_READ` or `AUDIT_MANAGE` reaches every engagement in the tenant.

## Tables

`audit_universe_entries`, `audit_plan_changes`, `audit_finding_responses`, `audit_action_extensions`, `audit_risks`, `audit_controls`, `audit_risk_controls`, `audit_risk_assessments`, `audit_annual_plans`, `audit_plan_entries`, `audit_engagements`, `audit_engagement_assignments`, `audit_engagement_specific_materiality`, `audit_workpaper_folders`, `audit_workpaper_files`, `audit_workpaper_links`, `audit_review_notes`, `audit_sampling_plans`, `audit_sample_items`, `audit_tests`, `audit_exceptions`, `audit_findings`, `audit_action_plans`, `audit_shares`, `audit_events`, `audit_evidence_requests` (with comments, rounds and round files), `audit_queries` (with messages), `audit_pack_runs`, `audit_reports` (with sections, fact items, people, amendments), `audit_quality_reviews`, `audit_quality_checks`, `audit_followup_items`, `audit_followup_links`, `audit_investigations` (with evidence, log and members), `audit_programme_steps`, `audit_monitor_alerts`, `audit_dashboard_snapshots`, `audit_settings`. Some of these (evidence requests, queries, packs, shares) serve the separate Auditor module.

## Weaknesses found

Confirmed in code:

1. **(Fixed in patch 0382.) A workpaper's preparer could review and sign off their own file.** `InternalAuditService.updateWorkpaperFileStatus` carries a comment that the check is "not yet wired", and the entity methods `markReviewed` and `signOff` do not compare people.
2. **Workpaper files are stored inside the database row** as base64 text (`file_content_base64`), not in the shared Documents store. Downloads were written to the platform audit trail, but no file hash was recorded, so a changed file could not be detected, and there was no per-file access history. (Hash and access log added in patch 0383; the storage location is unchanged.)
3. **(Creator check added in patch 0384; change history added in 0388.) Annual plan approval had no creator check** and the plan kept no history of changes after approval. Changes are now recorded with a reason, but a changed plan is not sent back for re-approval and there are no numbered plan versions.
4. **(Partly addressed in patch 0384: after plan approval only an administrator can override, and every override is logged.) A risk override has no second person.** The user recorded as approver (`override_approved_by`) is the user who performed the override.
5. **Five coarse permissions.** `AUDIT_MANAGE` covers 39 endpoints on its own, plus 21 shared with admin, so preparing, reviewing, approving and configuring are not separable.
6. **The universe has no link to risks and controls.** (Hierarchy, type, owners and review frequency were added in 0386.)
7. **The risk register is not yet connected to assessments.** A risk register, control library and risk-to-control mapping exist since 0387, but the per-area risk assessment and heat map still use their own scores, and controls are not yet tested through engagements.
8. **Engagement lifecycle has four statuses**, with no approval step before fieldwork and no conflict-of-interest declaration.

Not checked: query performance, front-end behaviour of each screen, whether every endpoint filters by tenant (the sampled code does), and the content of seed data (V277).

## What is already good

- Report issue is frozen and versioned.
- Review notes block workpaper sign-off until cleared.
- Investigation access is double-locked and its log is tamper-evident.
- An action's owner cannot validate their own action.
- Findings can be shared externally only when closed.
- Monitoring already looks for permission conflicts.
