# Internal Audit: permission plan

Today there are five permissions (see [03](03-ENDPOINTS-AND-PERMISSIONS.md)). This document lists the split proposed in the product plan, which parts ship first, and the separation rules that go with them. Proposed keys are not in the repository until a patch says so.

## Separation rules (target)

| Action | Rule | Status |
|---|---|---|
| Review a workpaper | Not the person who prepared it | In place (0382) |
| Sign off a workpaper | Not the preparer, not the reviewer | In place (0382) |
| Approve an annual plan | Not the person who created it, unless a reason of 10 to 300 characters is recorded | In place (0384) |
| Override a risk score for an area in an approved or active plan | A request that a different approver accepts (409 `SECOND_PERSON_REQUIRED` on a direct change); a one-person team waives with a recorded reason. Every override is recorded with before and after | In place (0384, 0393) |
| Validate an action plan | Not the owner | Already in place |
| Approve a report | Approver is a named person through the approvals engine | Already in place |
| Approve a risk acceptance | Not the risk owner | Not built (stage D) |
| Verify remediation | Not the action owner | Already in place for validation |
| Investigation access | Named on the case | Already in place |

A waiver for a one-person team needs `AUDIT_ADMIN`, a written reason of 10 to 300 characters, and is written to the audit trail.

## First split (patch 0385, migration V1096, in place)

New permissions. The first two are granted to every role that holds `AUDIT_MANAGE`, the last two to every role that holds `AUDIT_ADMIN`, so nobody's access changed:

| New permission | Covers |
|---|---|
| `AUDIT_WORKPAPER_REVIEW` | Mark a workpaper reviewed or signed off |
| `AUDIT_PLAN_APPROVE` | Approve an annual plan |
| `AUDIT_RISK_OVERRIDE` | Override a calculated risk score |
| `AUDIT_EVIDENCE_READ_LOG` | See the access log of workpaper files |

The endpoints accept the new permission **or** the old one (`AUDIT_MANAGE` or `AUDIT_ADMIN`), so existing roles keep working. On the workpaper status endpoint the new permission lets a person review and sign off only; preparing and reopening still need `AUDIT_MANAGE` (403 `ACTION_NOT_PERMITTED`). Giving someone only `AUDIT_WORKPAPER_REVIEW` plus `AUDIT_READ` makes a reviewer who cannot prepare. A later patch removes `AUDIT_MANAGE` from roles by a guarded script, as was done for the Accountant module.

## Second split (patch 0394, migration V1129, in place)

Ten more permissions, each granted to every role that holds the permission it was split from, so nobody's access changed. Each endpoint accepts the new permission **or** the old one.

| New permission | Split from | Endpoints | Covers |
|---|---|---|---|
| `AUDIT_UNIVERSE_MANAGE` | `AUDIT_MANAGE` | 4 | Create, change and deactivate universe entries; record risk assessments |
| `AUDIT_RISK_REGISTER_MANAGE` | `AUDIT_MANAGE` | 6 | Create and change risks and controls; link and unlink them |
| `AUDIT_PLAN_MANAGE` | `AUDIT_MANAGE` | 4 | Create a plan; add, change and remove plan entries (approval stays `AUDIT_PLAN_APPROVE`) |
| `AUDIT_ENGAGEMENT_MANAGE` | `AUDIT_MANAGE` | 4 | Start an engagement; assign the team; planning; specific materiality |
| `AUDIT_TESTING_MANAGE` | `AUDIT_MANAGE` | 6 | Sampling plans and their review; tests, results, exceptions and dismissals |
| `AUDIT_WORKPAPER_MANAGE` | `AUDIT_MANAGE` | 10 | Workpaper folders; upload, delete and restore files; review notes; links (review and sign-off stay `AUDIT_WORKPAPER_REVIEW`) |
| `AUDIT_FINDING_MANAGE` | `AUDIT_MANAGE` | 9 | Raise findings; management responses; resolve, reopen, withdraw sharing; create, validate, return and cancel action plans |
| `AUDIT_FINDING_CLOSE` | `AUDIT_ADMIN` | 1 | Close a finding (sensitive) |
| `AUDIT_EXTERNAL_SHARE` | `AUDIT_ADMIN` | 1 | Share a closed finding externally (sensitive) |
| `AUDIT_SETTINGS_MANAGE` | `AUDIT_ADMIN` | 2 | Change or reset settings (sensitive) |

**Left on the old permissions on purpose** (the code inside them decides what a manager or administrator may do, so splitting needs its own change): action completion and extension requests, extension approval, reports and their issue, programmes, quality reviews, follow-ups, monitoring scans and alert review, report submit and amend, and "My tasks". Investigations (`AUDIT_INVESTIGATE`) and the committee report (`AUDIT_COMMITTEE_READ`) already have their own permissions. Read endpoints still use `AUDIT_READ`.

The screens for the risk register, workpaper upload and review notes now show their buttons to holders of the new permission. Other screens still look for `AUDIT_MANAGE`, so a role should keep `AUDIT_MANAGE` until the old permission is retired.

## Retiring AUDIT_MANAGE and AUDIT_ADMIN (patch 0398, not yet safe to apply)

Two hand-run SQL files sit beside this document, as for the Accountant module. Neither is a Flyway migration.

- `check-legacy-readiness.sql` is read-only. It lists each role that still holds `AUDIT_MANAGE` or `AUDIT_ADMIN` and how many of the permissions they were split into (9 and 5) the role holds, any split permission missing from the database, and who holds the sensitive ones.
- `retire-legacy-permissions.sql` removes `AUDIT_MANAGE` from a role only if it holds all 9 split permissions, and `AUDIT_ADMIN` only if it holds all 5. A role missing any is skipped and reported. It deletes only `role_permissions` rows, never the permission itself, never `AUDIT_READ`. It is a dry run unless `-v apply=on` is given, and **applying also needs `-v endpoints_ready=on`**, otherwise it refuses and rolls back.

`endpoints_ready` exists because 29 endpoint annotations still accept only `AUDIT_MANAGE` or `AUDIT_ADMIN` (plus `AUDIT_READ`). Removing the old permission from a role today would lock it out of: report drafting, sections, people, factual review, reopen and issue; programme steps; quality reviews and metrics; follow-up findings; monitoring alert review; action extension requests, withdrawals and action completion; and two endpoints in the main controller. `AuditLegacyRetirementTest` pins that number. Each time endpoints are split the test fails until the number is lowered; at 0 the `endpoints_ready` switch can be dropped.

What it takes to get to 0, in order: split the report, programme, quality, follow-up and monitoring endpoints into their own permissions (the screens already read `AUDIT_MANAGE`, so they need the new names too); move the "owner or manager" checks inside action completion and extensions to the new permission; then run the readiness check, fix the roles it lists, and run the script as a dry run before applying. Keep the "removed" list it prints: it is the undo list.

## Remaining target families

Taken from the product plan and to be added in later patches: configuration and methodology; universe; risk assessment; planning; engagements; programmes; workpapers; evidence (upload, classify, share, restrict, export); findings; actions (assign, verify, close, reopen, risk acceptance); reports (draft, review, approve, issue, distribute); committee; quality; investigations; external sharing; integrations.

## Scopes (target)

Tenant (in place), engagement assignment, legal entity, branch, department, confidentiality class, external share grant. None except tenant are enforced today.
