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

- `check-legacy-readiness.sql` is read-only. It lists each role that still holds `AUDIT_MANAGE` or `AUDIT_ADMIN` and how many of the permissions they were split into (15 and 7) the role holds, any split permission missing from the database, and who holds the sensitive ones.
- `retire-legacy-permissions.sql` removes `AUDIT_MANAGE` from a role only if it holds all 15 split permissions, and `AUDIT_ADMIN` only if it holds all 7. A role missing any is skipped and reported. It deletes only `role_permissions` rows, never the permission itself, never `AUDIT_READ`. It is a dry run unless `-v apply=on` is given, and **applying also needs `-v endpoints_ready=on`**, otherwise it refuses and rolls back.

`endpoints_ready` is kept as a deliberate second confirmation. Since patch 0399 no endpoint annotation accepts only `AUDIT_MANAGE` or `AUDIT_ADMIN` (plus `AUDIT_READ`); `AuditLegacyRetirementTest` pins that number at 0, so a new endpoint that takes only an old permission fails the build.

Before applying: run the readiness check, fix the roles it lists, run the script as a dry run, then apply. Keep the "removed" list it prints: it is the undo list. Two edges to know about: a role that holds `AUDIT_ADMIN` but not `AUDIT_MANAGE` received the report, programme, quality, follow-up and monitoring permissions in V1133 (those endpoints accepted either), but not `AUDIT_ACTION_MANAGE`, which the extension endpoints granted to `AUDIT_MANAGE` alone; and the two report endpoints in the main controller (submit for sign-off, amend), which took `AUDIT_MANAGE` alone, now also take `AUDIT_REPORT_MANAGE`.

## Third split (patch 0399, migration V1133, in place)

Eight more permissions, each granted to every role that held the permission it was split from. Each endpoint accepts the new permission **or** the old one, so nobody's access changed.

| New permission | Split from | What it covers |
|---|---|---|
| `AUDIT_REPORT_MANAGE` | `AUDIT_MANAGE` or `AUDIT_ADMIN` | Draft reports, sections, people, factual-accuracy review, reopen; submit for sign-off and amend (main controller) |
| `AUDIT_PROGRAMME_MANAGE` | `AUDIT_MANAGE` or `AUDIT_ADMIN` | Apply a programme, edit steps, raise a finding from a step |
| `AUDIT_QUALITY_MANAGE` | `AUDIT_MANAGE` or `AUDIT_ADMIN` | Engagement quality reviews and metrics |
| `AUDIT_FOLLOWUP_MANAGE` | `AUDIT_MANAGE` or `AUDIT_ADMIN` | Follow-up engagements and assessments |
| `AUDIT_MONITORING_MANAGE` | `AUDIT_MANAGE` or `AUDIT_ADMIN` | Run the monitoring scan, review alerts |
| `AUDIT_ACTION_MANAGE` | `AUDIT_MANAGE` | Request, approve, reject or withdraw extensions; complete an action as a manager; "My tasks" validation list |
| `AUDIT_REPORT_ISSUE` (sensitive) | `AUDIT_ADMIN` | Issue a report |
| `AUDIT_HEAD_APPROVE` (sensitive) | `AUDIT_ADMIN` | Decide a third-or-later extension; waive the workpaper separation rule; receive head-of-audit approval alerts |

Code that decides what a manager may do (report issue and list views, action completion and extensions, "My tasks") now treats the new permissions as manager permissions. The monitoring segregation check also flags `ACCOUNTING_MANAGE` together with `AUDIT_ENGAGEMENT_MANAGE`, because `AUDIT_MANAGE` will disappear from roles. The engagement, action and settings screens read the new permissions too.

## Engagement scoping (patch 0400, migration V1134)

A company switch in Audit Settings ("Who sees which engagement"), **off by default**. When on, a person without `AUDIT_ADMIN` or `AUDIT_HEAD_APPROVE` sees only engagements they are assigned to (any role) or created. Anyone else gets 404 `ENGAGEMENT_NOT_FOUND`, so the engagement's existence is not revealed. Turning it on or off needs `AUDIT_ADMIN` or `AUDIT_SETTINGS_MANAGE` and is written to the audit trail as `AUDIT_ENGAGEMENT_SCOPING_CHANGED`.

Covered: `GET /engagements` (filtered), every `/engagements/{id}/...` route in the main controller (16), the engagement summary and workpaper list (2), programme routes under an engagement (4), follow-up start, get and assess (3). `EngagementAccessRulesTest` counts the guarded routes so a new one without the guard is noticed.

Added in patch 0401: routes opened by the id of something inside an engagement (finding, action plan, extension request, workpaper file and its download, integrity check and access log, review note, sampling plan, sample, test, exception, report, quality review) look up that item's engagement and apply the same rule; the report, quality-review and follow-up lists are filtered. A report can still be read by a person named as a recipient without being assigned, because the report service already limits them to their own reports; managers are scoped. An id that matches nothing is left to the service to report as not found.

Added in patch 0402: the dashboard (findings, severity counts, overdue actions) is computed from the visible engagements only; the activity feed drops events about engagements, findings and workpapers the person may not see; the completed-actions validation queue in "My tasks" is limited the same way (a person's own actions and findings always show); and linking a monitoring alert to a finding checks that the finding is visible.

Deliberately tenant-wide: the trend comparison (its saved snapshots are company figures), the risk heat map (universe areas and risk levels, no engagements), the audit committee report (the committee's audience reads the whole programme), and monitoring alerts themselves (they are about ledger transactions, not engagements). Not covered yet: investigations (they have their own membership list) and the risk register's links from a risk to findings. Check those before relying on scoping for confidentiality. Scoping by legal entity is not built: the audit universe has no link to a company entity.

## Remaining target families

Taken from the product plan and to be added in later patches: configuration and methodology; universe; risk assessment; planning; engagements; programmes; workpapers; evidence (upload, classify, share, restrict, export); findings; actions (assign, verify, close, reopen, risk acceptance); reports (draft, review, approve, issue, distribute); committee; quality; investigations; external sharing; integrations.

## Scopes (target)

Tenant (in place), engagement assignment, legal entity, branch, department, confidentiality class, external share grant. None except tenant are enforced today.

## Entity scopes (0455 foundation, G9)

Two platform permissions now exist: `ENTITY_READ` and `ENTITY_MANAGE`. Roles that hold `AUDIT_READ` also got `ENTITY_READ`, and roles that hold `AUDIT_ADMIN` also got `ENTITY_MANAGE`, so the entity pickers work on the day it runs. The access chain is tenant, organisation, legal entity, business unit, engagement, resource; an assignment covers its own level and the levels beneath it, never above or beside (tested in `EntityRulesTest`). Nothing in Internal Audit reads assignments yet, so no audit access changes in 0455. The audit-specific scope permissions come with the Internal Audit link patches.

### Entity scoping (0458)

A second company switch, separate from engagement scoping and off by default. When on, an engagement is visible to a person only if **every** line of its scope list (V1157) is covered by one of their current entity assignments (V1156): an organisation assignment covers that organisation's entities, an entity assignment covers the entity and its units, a business unit assignment covers only that unit (and not a line for the whole entity). Assignments with an end date or a future start are ignored. `AUDIT_ADMIN`, `AUDIT_HEAD_APPROVE` and the new `AUDIT_CROSS_ENTITY_READ` are not limited; the last was given to every role holding either of the first two. `AUDIT_READ` on its own grants no entity. An engagement with no scope list is not limited by this switch, so turning it on hides nothing that was never scoped; the overview shows how many there are. Entity scoping combines with engagement scoping: both must allow. A person who may not see an engagement gets 404, as before. Tested in `EntityAccessRulesTest`.
