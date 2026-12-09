# Internal Audit: endpoints and the permission each needs

Taken from the controllers on 2026-12-03 (118 endpoints at the survey; the two AuditEvidence rows at the end were added by patch 0383). `MANAGE/ADMIN` means either permission is accepted. "in service" means the controller lets any signed-in user in and the service decides (named reviewers and recipients on reports).

| Controller | Endpoints | Permission needed |
|---|---|---|
| AuditActionPlan | 7 | manage (4), read (2), read or manage (1) |
| AuditCommitteeReport | 1 | committee_read or read (1) |
| AuditEngagementSummary | 2 | read (2) |
| AuditFollowUp | 4 | read (2), manage or admin (2) |
| AuditHeatMap | 1 | read (1) |
| AuditInvestigation | 11 | investigate (11) |
| AuditMonitoring | 3 | manage or admin (2), read (1) |
| AuditMyTasks | 1 | read (1) |
| AuditProgramme | 5 | manage or admin (3), read (2) |
| AuditQuality | 8 | read (4), manage or admin (4) |
| AuditRemediation | 1 | read (1) |
| AuditReport | 14 | manage or admin (10), in service (3), admin (1) |
| AuditSettings | 3 | admin (2), read (1) |
| AuditWorkpaperDownload | 1 | read (1) |
| InternalAudit | 44 | manage (29), read (12), admin (3) |
| InternalAuditDashboard | 3 | read (3) |
| WorkpaperReview | 9 | manage (6), read (3) |

## Every endpoint

| Controller | Method | Path | Permission |
|---|---|---|---|
| AuditActionPlan | GET | `/findings/{findingId}/action-plans` | READ |
| AuditActionPlan | POST | `/findings/{findingId}/action-plans` | MANAGE |
| AuditActionPlan | GET | `/action-plans/overdue` | READ |
| AuditActionPlan | POST | `/action-plans/{id}/complete` | READ or MANAGE |
| AuditActionPlan | POST | `/action-plans/{id}/validate` | MANAGE |
| AuditActionPlan | POST | `/action-plans/{id}/return` | MANAGE |
| AuditActionPlan | POST | `/action-plans/{id}/cancel` | MANAGE |
| AuditRetention | GET | `/retention` | READ |
| AuditRetention | PUT | `/retention/years` | ADMIN or SETTINGS_MANAGE |
| AuditRetention | POST | `/retention/holds` | ADMIN or HEAD_APPROVE |
| AuditRetention | POST | `/retention/holds/{id}/release` | ADMIN or HEAD_APPROVE |
| AuditEngagementLifecycle | GET | `/engagements/{id}/lifecycle` | READ |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/declaration` | READ (and on the engagement's team; for yourself only) |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/start-requests` | MANAGE or ENGAGEMENT_MANAGE |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/start-requests/{requestId}/approve` | ADMIN, HEAD_APPROVE or PLAN_APPROVE |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/start-requests/{requestId}/reject` | ADMIN, HEAD_APPROVE or PLAN_APPROVE |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/start-requests/{requestId}/withdraw` | MANAGE or ENGAGEMENT_MANAGE (the requester) |
| AuditEngagementLifecycle | POST | `/engagements/{id}/lifecycle/move` | MANAGE or ENGAGEMENT_MANAGE |
| AuditActionExtension | GET | `/action-plans/{id}/extensions` | READ |
| AuditActionExtension | POST | `/action-plans/{id}/extensions` | READ or MANAGE (owner of the action, or a manager) |
| AuditActionExtension | GET | `/action-plan-extensions/pending` | READ |
| AuditActionExtension | POST | `/action-plan-extensions/{id}/approve` | MANAGE (ADMIN from the third extension) |
| AuditActionExtension | POST | `/action-plan-extensions/{id}/reject` | MANAGE |
| AuditActionExtension | POST | `/action-plan-extensions/{id}/withdraw` | READ or MANAGE (the requester) |
| AuditCommitteeReport | GET | `/committee-report` | COMMITTEE_READ or READ |
| AuditEngagementSummary | GET | `/engagements/{id}/summary` | READ |
| AuditEngagementSummary | GET | `/engagements/{id}/workpapers` | READ |
| AuditFollowUp | GET | `/follow-ups` | READ |
| AuditFollowUp | GET | `/follow-ups/{engagementId}` | READ |
| AuditFollowUp | POST | `/follow-ups` | MANAGE or ADMIN |
| AuditFollowUp | PUT | `/follow-ups/{engagementId}/findings/{findingId}` | MANAGE or ADMIN |
| AuditHeatMap | GET | `/heat-map` | READ |
| AuditInvestigation | GET | `/investigations` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations` | INVESTIGATE |
| AuditInvestigation | GET | `/investigations/{id}` | INVESTIGATE |
| AuditInvestigation | GET | `/investigations/{id}/verify` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations/{id}/members` | INVESTIGATE |
| AuditInvestigation | DELETE | `/investigations/{id}/members/{userId}` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations/{id}/notes` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations/{id}/evidence` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations/{id}/evidence/{evidenceId}/transfer` | INVESTIGATE |
| AuditInvestigation | PUT | `/investigations/{id}/status` | INVESTIGATE |
| AuditInvestigation | POST | `/investigations/{id}/close` | INVESTIGATE |
| AuditMonitoring | GET | `/monitoring/alerts` | READ |
| AuditMonitoring | POST | `/monitoring/scan` | MANAGE or ADMIN |
| AuditMonitoring | POST | `/monitoring/alerts/{id}/review` | MANAGE or ADMIN |
| AuditMyTasks | GET | `/my-tasks` | READ |
| AuditProgramme | GET | `/programme/library` | READ |
| AuditProgramme | GET | `/programme/engagements/{engagementId}` | READ |
| AuditProgramme | POST | `/programme/engagements/{engagementId}/apply` | MANAGE or ADMIN |
| AuditProgramme | PUT | `/programme/engagements/{engagementId}/steps/{code}` | MANAGE or ADMIN |
| AuditProgramme | PUT | `/programme/engagements/{engagementId}/steps/{code}/finding` | MANAGE or ADMIN |
| AuditQuality | GET | `/quality/checklist` | READ |
| AuditQuality | GET | `/quality/reviews` | READ |
| AuditQuality | GET | `/quality/reviews/{id}` | READ |
| AuditQuality | POST | `/quality/reviews` | MANAGE or ADMIN |
| AuditQuality | PUT | `/quality/reviews/{id}/checks/{code}` | MANAGE or ADMIN |
| AuditQuality | POST | `/quality/reviews/{id}/complete` | MANAGE or ADMIN |
| AuditQuality | POST | `/quality/reviews/{id}/cancel` | MANAGE or ADMIN |
| AuditQuality | GET | `/quality/metrics` | READ |
| AuditRemediation | GET | `/remediation` | READ |
| AuditReport | GET | `/reports/templates` | MANAGE or ADMIN |
| AuditReport | GET | `/reports` | in service |
| AuditReport | GET | `/reports/{id}` | in service |
| AuditReport | POST | `/reports` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/new-version` | MANAGE or ADMIN |
| AuditReport | PUT | `/reports/{id}/sections/{position}` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/people` | MANAGE or ADMIN |
| AuditReport | DELETE | `/reports/{id}/people/{personId}` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/factual-review/start` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/factual-review/items` | in service |
| AuditReport | POST | `/reports/{id}/factual-review/items/{itemId}/respond` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/factual-review/close` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/reopen` | MANAGE or ADMIN |
| AuditReport | POST | `/reports/{id}/issue` | ADMIN |
| AuditSettings | GET | `/settings` | READ |
| AuditSettings | PUT | `/settings` | ADMIN |
| AuditSettings | DELETE | `/settings` | ADMIN |
| AuditWorkpaperDownload | GET | `/workpaper-files/{fileId}/content` | READ |
| InternalAudit | GET | `/universe` | READ |
| InternalAudit | POST | `/universe` | MANAGE (accepts parentId, entityType, owners, auditFrequencyMonths since 0386) |
| InternalAudit | PUT | `/universe/{id}` | MANAGE |
| InternalAudit | POST | `/universe/{id}/deactivate` | MANAGE (409 `HAS_CHILDREN` if active children) |
| InternalAudit | GET | `/universe/{id}/risk-assessments` | READ |
| InternalAudit | POST | `/universe/{id}/risk-assessments` | MANAGE |
| InternalAudit | GET | `/risks` | READ |
| InternalAudit | POST | `/risks` | MANAGE |
| InternalAudit | PUT | `/risks/{id}` | MANAGE |
| InternalAudit | GET | `/risks/{id}/acceptances` | READ |
| InternalAudit | POST | `/risks/{id}/acceptances` | MANAGE (or `AUDIT_RISK_REGISTER_MANAGE`) |
| InternalAudit | GET | `/risk-acceptances/pending` | READ |
| InternalAudit | POST | `/risk-acceptances/{id}/approve` and `/reject` | ADMIN (or `AUDIT_PLAN_APPROVE`) |
| InternalAudit | POST | `/risk-acceptances/{id}/withdraw` | MANAGE (or `AUDIT_RISK_REGISTER_MANAGE`); the requester only |
| InternalAudit | GET | `/controls` | READ |
| InternalAudit | GET | `/controls/{id}/tests` | READ |
| InternalAudit | POST | `/controls/{id}/tests` | MANAGE (or `AUDIT_RISK_REGISTER_MANAGE`) |
| InternalAudit | POST | `/controls` | MANAGE |
| InternalAudit | PUT | `/controls/{id}` | MANAGE |
| InternalAudit | PUT | `/risks/{riskId}/controls/{controlId}` | MANAGE |
| InternalAudit | DELETE | `/risks/{riskId}/controls/{controlId}` | MANAGE |
| InternalAudit | POST | `/risk-assessments/{id}/override` | MANAGE (refused with 409 once the area is in an approved plan) |
| AuditRiskOverride | GET | `/risk-assessments/{id}/override-requests` | READ |
| AuditRiskOverride | POST | `/risk-assessments/{id}/override-requests` | MANAGE or AUDIT_RISK_OVERRIDE |
| AuditRiskOverride | GET | `/risk-override-requests/pending` | READ |
| AuditRiskOverride | POST | `/risk-override-requests/{id}/approve` | ADMIN or AUDIT_PLAN_APPROVE |
| AuditRiskOverride | POST | `/risk-override-requests/{id}/reject` | ADMIN or AUDIT_PLAN_APPROVE |
| AuditRiskOverride | POST | `/risk-override-requests/{id}/withdraw` | MANAGE or AUDIT_RISK_OVERRIDE |
| InternalAudit | GET | `/plans` | READ |
| InternalAudit | GET | `/plans/{id}` | READ |
| AuditPlanChange | GET | `/plans/{id}/versions` | READ |
| AuditPlanChange | GET | `/plans/{id}/change-requests` | READ |
| AuditPlanChange | POST | `/plans/{id}/change-requests` | MANAGE (or `AUDIT_PLAN_MANAGE`) |
| AuditPlanChange | GET | `/plan-change-requests/pending` | READ |
| AuditPlanChange | POST | `/plan-change-requests/{id}/approve` and `/reject` | ADMIN (or `AUDIT_PLAN_APPROVE`) |
| AuditPlanChange | POST | `/plan-change-requests/{id}/withdraw` | MANAGE (or `AUDIT_PLAN_MANAGE`); the requester only |
| InternalAudit | POST | `/plans` | MANAGE |
| InternalAudit | POST | `/plans/{id}/approve` | ADMIN |
| InternalAudit | POST | `/plans/{id}/entries` | MANAGE (optional `reason`; required once the plan is approved) |
| InternalAudit | PUT | `/plans/{id}/entries/{entryId}` | MANAGE (reason needed once the plan is approved) |
| InternalAudit | DELETE | `/plans/{id}/entries/{entryId}` | MANAGE (draft plans only) |
| InternalAudit | GET | `/plans/{id}/changes` | READ |
| InternalAudit | GET | `/engagements` | READ |
| InternalAudit | POST | `/engagements` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/assignments` | MANAGE |
| InternalAudit | PUT | `/engagements/{id}/planning` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/specific-materiality` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/workpaper-folders` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/workpaper-folders` | READ |
| InternalAudit | POST | `/engagements/{id}/workpaper-files` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/workpaper-folders/{folderId}/files` | READ |
| InternalAudit | GET | `/engagements/{id}/workpaper-folders/{folderId}/files/deleted` | READ |
| InternalAudit | POST | `/workpaper-files/{fileId}/status` | MANAGE |
| InternalAudit | DELETE | `/workpaper-files/{fileId}` | MANAGE |
| InternalAudit | POST | `/workpaper-files/{fileId}/restore` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/sampling-plans` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/sampling-plans` | READ |
| InternalAudit | POST | `/sampling-plans/{id}/review` | MANAGE |
| InternalAudit | POST | `/sample-items/{id}/tests` | MANAGE |
| InternalAudit | POST | `/tests/{id}/result` | MANAGE |
| InternalAudit | POST | `/tests/{id}/exceptions` | MANAGE |
| InternalAudit | POST | `/exceptions/{id}/dismiss` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/exceptions` | READ |
| InternalAudit | POST | `/engagements/{id}/findings` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/findings` | READ |
| InternalAudit | POST | `/findings/{id}/management-response` | MANAGE |
| InternalAudit | GET | `/findings/{id}/management-responses` | READ |
| InternalAudit | POST | `/findings/{id}/resolve` | MANAGE |
| InternalAudit | POST | `/findings/{id}/close` | ADMIN |
| InternalAudit | POST | `/findings/{id}/reopen` | MANAGE |
| InternalAudit | POST | `/findings/{id}/share-externally` | ADMIN |
| InternalAudit | POST | `/findings/{id}/withdraw-sharing` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/report/submit` | MANAGE |
| InternalAudit | POST | `/engagements/{id}/report/amend` | MANAGE |
| InternalAudit | GET | `/engagements/{id}/report/status` | READ |
| InternalAuditDashboard | GET | `/dashboard` | READ |
| InternalAuditDashboard | GET | `/dashboard/trends` | READ |
| InternalAuditDashboard | GET | `/dashboard/activity` | READ |
| WorkpaperReview | GET | `/workpapers/{id}/review-notes` | READ |
| WorkpaperReview | POST | `/workpapers/{id}/review-notes` | MANAGE |
| WorkpaperReview | POST | `/review-notes/{id}/respond` | MANAGE |
| WorkpaperReview | POST | `/review-notes/{id}/clear` | MANAGE |
| WorkpaperReview | POST | `/review-notes/{id}/return` | MANAGE |
| WorkpaperReview | GET | `/workpapers/{id}/links` | READ |
| WorkpaperReview | POST | `/workpapers/{id}/links` | MANAGE |
| WorkpaperReview | DELETE | `/workpapers/{id}/links/{linkId}` | MANAGE |
| WorkpaperReview | GET | `/linked-workpapers` | READ |
| AuditEvidence | GET | `/workpaper-files/{fileId}/integrity` | READ |
| AuditEvidence | GET | `/workpaper-files/{fileId}/access-log` | ADMIN |

As of patch 0385 four endpoints also accept a narrower permission: workpaper status (`AUDIT_WORKPAPER_REVIEW` for review and sign-off), annual plan approve (`AUDIT_PLAN_APPROVE`), risk override (`AUDIT_RISK_OVERRIDE`), and the access log (`AUDIT_EVIDENCE_READ_LOG`). The table above shows the original single permission.

As of patch 0394 forty-seven more endpoints also accept a narrower permission: see the second split in [04](04-PERMISSION-PLAN.md#second-split-patch-0394-migration-v1129-in-place) for which. As of patch 0399 the remaining twenty-nine endpoints do too: see the third split in [04](04-PERMISSION-PLAN.md#third-split-patch-0399-migration-v1133-in-place). The table above shows the original single permission.

### Finding insight (0406)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/finding-guide` | AUDIT_READ | Root-cause categories and severity meanings |
| GET `/finding-insights/summary` | AUDIT_READ | Company-wide counts; not limited by engagement scoping |
| GET `/engagements/{id}/findings/similar?title=` | AUDIT_READ | Suggestions only; engagement guard |
| GET `/engagements/{id}/finding-insights` | AUDIT_READ | Engagement guard |
| GET `/findings/{id}/insight` | AUDIT_READ | Engagement guard |
| PUT `/findings/{id}/insight` | AUDIT_MANAGE or AUDIT_FINDING_MANAGE | Sets or clears category and repeat link; audit trail |

| GET `/settings/fieldwork-gate` | AUDIT_READ | 0409 |
| PUT `/settings/fieldwork-gate` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | 0409; audit trail |

### Capacity planning (0410)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/capacity/{year}` | AUDIT_READ | Auditors, plan entries, totals |
| PUT `/capacity/{year}/auditors/{userId}` | AUDIT_MANAGE or AUDIT_PLAN_MANAGE | Days available; audit trail |
| PUT `/capacity/plan-entries/{entryId}/budget` | AUDIT_MANAGE or AUDIT_PLAN_MANAGE | null clears; audit trail |
| PUT `/capacity/plan-entries/{entryId}/allocations/{userId}` | AUDIT_MANAGE or AUDIT_PLAN_MANAGE | 0 or null removes; audit trail |

### Methodology (0412)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/methodology`, `/methodology/{id}` | AUDIT_READ | |
| POST `/methodology`, PUT/DELETE `/methodology/{id}` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | Drafts only; audit trail |
| POST `/methodology/{id}/items`, PUT/DELETE `/methodology/{id}/items/{itemId}` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | Drafts only |
| GET `/settings/methodology-close-gate` | AUDIT_READ | Whether closing waits for every requirement to have an outcome |
| PUT `/settings/methodology-close-gate` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | Audit trail; off by default |
| POST `/methodology/{id}/publish` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Freezes the version, retires the previous one |
| GET `/engagements/{id}/methodology` | AUDIT_READ | Engagement guard |
| PUT `/engagements/{id}/methodology/pin` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | Engagement guard |
| PUT `/engagements/{id}/methodology/items/{itemId}` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | Engagement guard; audit trail |

### Setup and usage (0414)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/setup` | AUDIT_READ | Checklist and progress |
| GET `/usage` | AUDIT_READ | Meters and soft limits |
| PUT `/usage/limits/{meter}` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | null clears; audit trail; shows only, never blocks |

### Committee meetings (0416)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/committee/meetings`, `/committee/meetings/{id}` | AUDIT_COMMITTEE_READ or AUDIT_READ | Meeting, pack, decisions |
| GET `/committee/meetings/{id}/reports/{reportId}` | AUDIT_COMMITTEE_READ or AUDIT_READ | Only reports in the pack; read goes on the audit trail |
| POST `/committee/meetings`, PUT `/committee/meetings/{id}` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | PUT only while planned |
| POST `/committee/meetings/{id}/hold`, `/cancel` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Once |
| POST/DELETE `/committee/meetings/{id}/reports[/{reportId}]` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Planned meeting, issued report |
| POST `/committee/meetings/{id}/decisions`, `/decisions/{decisionId}/done` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Held meeting; done needs a note |

### Monitoring settings (0418)

| Method and path | Permission | Notes |
|---|---|---|
| GET `/monitoring/settings` | AUDIT_READ | Saved and built-in values, rules on or off |
| PUT `/monitoring/settings` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_MONITORING_MANAGE | Audit trail; used by manual and scheduled scans |
| GET `/committee/meetings/{id}/responses` | AUDIT_COMMITTEE_READ or AUDIT_READ | Acknowledgements and questions, with the caller's counts |
| POST `/committee/meetings/{id}/reports/{reportId}/acknowledge`, `/questions` | AUDIT_COMMITTEE_READ | Audit trail; once per member per report for acknowledgements |
| POST `/committee/meetings/{id}/responses/{responseId}/answer` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Audit trail |
| GET `/capacity/{year}/staffing` | AUDIT_READ | Allocated versus assigned people per engagement; read only |
| GET `/monitoring/custom-rules` | AUDIT_READ | The company's own monitoring rules |
| POST `/monitoring/custom-rules`, PUT/DELETE `/monitoring/custom-rules/{id}` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_MONITORING_MANAGE | Plain conditions only; up to 20; audit trail |
| POST `/monitoring/custom-rules/preview` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_MONITORING_MANAGE | What a rule would find; saves nothing |
| GET `/committee/meetings/{id}/minutes` | AUDIT_COMMITTEE_READ or AUDIT_READ | Draft or approved minutes |
| PUT `/committee/meetings/{id}/minutes`, POST `.../minutes/approve` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Held meetings only; frozen once approved; audit trail |
| GET `/engagements/{id}/methodology/evidence` | AUDIT_READ | Workpaper files each requirement points at; engagement scoping |
| GET `/engagements/{id}/methodology/steps` | AUDIT_READ | Programme steps each requirement points at; engagement scoping |
| PUT, DELETE `/engagements/{id}/methodology/items/{itemId}/steps/{stepId}` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | Point a requirement at a programme step of the same engagement; unlink blocked by legal hold; closed engagements refused |
| PUT/DELETE `/engagements/{id}/methodology/items/{itemId}/workpapers/{workpaperId}` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | A pointer only; not on a closed engagement; unlink stopped by a legal hold; audit trail |

### Disposal decisions (0442)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/retention/disposal` | AUDIT_READ | Requests and decisions, with whether a legal hold applies now |
| POST `/retention/disposal` | AUDIT_ADMIN, AUDIT_HEAD_APPROVE or AUDIT_MANAGE | Put a closed engagement past retention forward; needs a reason; refused if held, not past retention, or already requested or approved |
| POST `/retention/disposal/{id}/approve` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Refused while held; approving your own request needs a reason |
| POST `/retention/disposal/{id}/reject` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Needs a reason |
| POST `/retention/disposal/{id}/withdraw` | AUDIT_ADMIN, AUDIT_HEAD_APPROVE or AUDIT_MANAGE | Only the person who asked |

### Time log (0445)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/time/engagements/{id}` | AUDIT_READ | Time logged on the engagement; engagement scoping |
| POST `/time/engagements/{id}` | AUDIT_MANAGE or AUDIT_WORKPAPER_MANAGE | Log your own time: quarter-hour steps, not in the future, at most 90 days back, not on a closed engagement, at most 24 hours a day |
| DELETE `/time/engagements/{id}/entries/{entryId}` | AUDIT_MANAGE or AUDIT_WORKPAPER_MANAGE | Only the person who logged it, inside the 90 day window, engagement open |
| GET `/time/{year}` | AUDIT_READ | Planned days against days worked for each plan entry; 8 hours to a day; over means more than 10% above plan |

### Multi-year strategy (0447)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/strategy` | AUDIT_READ | The strategies, newest first |
| GET `/strategy/{id}` | AUDIT_READ | Each audit area with its years in the strategy, its years in the annual plans, and what to look at |
| POST `/strategy` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Start a draft, up to five years |
| PUT `/strategy/{id}` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Name and objectives of a draft |
| PUT, DELETE `/strategy/{id}/coverage/{universeEntryId}/{planYear}` | AUDIT_MANAGE, AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Say an area is to be covered in a year; draft only |
| POST `/strategy/{id}/approve` | AUDIT_ADMIN or AUDIT_HEAD_APPROVE | Needs at least one area and year; frozen afterwards |

### Combined assurance (0450)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/assurance` | AUDIT_READ | Each audit area with its providers and what to look at |
| POST `/assurance` | AUDIT_MANAGE or AUDIT_UNIVERSE_MANAGE | List a provider (line, who, what they do, when last done, how often); up to 30 per area |
| PUT, DELETE `/assurance/{id}` | AUDIT_MANAGE or AUDIT_UNIVERSE_MANAGE | Change or remove |

### Data imports (0453)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/imports` | AUDIT_READ | Files imported so far, with a notice on how they are used |
| POST `/imports/preview` | AUDIT_MANAGE or AUDIT_MONITORING_MANAGE | Read a CSV and report every problem and five sample rows; nothing is stored |
| POST `/imports` | AUDIT_MANAGE or AUDIT_MONITORING_MANAGE | Import; all or nothing; up to 5,000 rows a file and 100,000 in all |
| DELETE `/imports/{id}` | AUDIT_MANAGE or AUDIT_MONITORING_MANAGE | Remove a file and its rows; alerts already filed stay |

### Shared entity model (0455, module `organisation`, not Internal Audit)

These routes sit under `/api/v1/organisation` and are used by every module. Reading the directory does not give access to any audit work on an entity; that is scoped by assignment.

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/organisations` | ENTITY_READ | Organisations; a default one is made for the business the first time it is needed |
| POST `/organisations` | ENTITY_MANAGE | Add an organisation |
| GET `/legal-entities`, `/legal-entities/{id}`, `/legal-entities/{id}/history` | ENTITY_READ | Legal entities (optionally by status), one entity, its status history |
| POST `/legal-entities`, PUT `/legal-entities/{id}` | ENTITY_MANAGE | Add or change; registration number kept with its issuing country; one number per country per business; parent loops refused |
| POST `/legal-entities/{id}/status` | ENTITY_MANAGE | Dormant, dissolved, sold, or back to active from dormant; a reason is needed and kept in the history; dissolved and sold are final |
| GET `/business-units` | ENTITY_READ | Optionally one legal entity |
| POST `/legal-entities/{id}/business-units`, POST `/business-units/{id}/status` | ENTITY_MANAGE | Add a unit; make it active or inactive |
| GET `/relationships` | ENTITY_READ | Optionally those touching one entity |
| POST `/relationships`, POST `/relationships/{id}/end` | ENTITY_MANAGE | Record a link between two entities (subsidiary of, branch of, joint venture, associate, shareholder); end it on a date, the record stays |
| GET `/assignments` | ENTITY_MANAGE | Who is assigned to which organisation, entity or unit |
| POST `/assignments`, DELETE `/assignments/{id}` | ENTITY_MANAGE | Assign, or end (the record stays, marked ended) |

### Entity scope (0457)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/entity-scope/overview` | AUDIT_READ | Universe items assigned, group-wide and unassigned; engagements with no scope |
| GET `/universe/{id}/entities` | AUDIT_READ | The entities and units a universe item is linked to, and its mode |
| PUT `/universe/{id}/entities` | AUDIT_MANAGE or AUDIT_UNIVERSE_MANAGE | Set the mode (ASSIGNED, GROUP_WIDE, UNASSIGNED) and the list; replaces it |
| GET `/engagements/{id}/entities` | AUDIT_READ | An engagement's scope (engagement scoping applies) |
| PUT `/engagements/{id}/entities` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | Set the scope; lines taken out are kept as removed; refused when the engagement is closed |
| POST `/engagements/{id}/entities/from-universe` | AUDIT_MANAGE or AUDIT_ENGAGEMENT_MANAGE | Start the scope from the universe item's entities; refused when there are none or a scope already exists |

### Entity scoping switch (0458)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/settings/entity-scoping` | AUDIT_READ | Whether entity scoping is on |
| PUT `/settings/entity-scoping` | AUDIT_ADMIN or AUDIT_SETTINGS_MANAGE | Turn it on or off; off by default |

### Entity tags on workpapers and findings (0461)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/engagements/{id}/entity-tags` | AUDIT_READ | Workpaper files and findings of the engagement that carry an entity tag (engagement scoping applies) |
| PUT `/workpaper-files/{id}/entity` | AUDIT_MANAGE or AUDIT_WORKPAPER_MANAGE | Tag with an entity (and business unit) inside the engagement's scope; send no entity to clear; refused when the engagement is closed or has no scope |
| PUT `/findings/{id}/entity` | AUDIT_MANAGE or AUDIT_FINDING_MANAGE | Same for a finding |

Changing an engagement's scope (`PUT /engagements/{id}/entities`) is refused while workpapers or findings are tagged with an entity or unit the new scope would drop.

### Document migration (0462, discovery only)

| Endpoint | Authority | Notes |
|---|---|---|
| GET `/document-migration` | AUDIT_DOCUMENT_MIGRATE | Files by status, percent done, and the files that need attention |
| POST `/document-migration/discover` | AUDIT_DOCUMENT_MIGRATE | Record the next batch (up to 500) of stored file versions and where each starts; repeatable; copies nothing |
| POST `/document-migration/items/{id}/exclude` | AUDIT_DOCUMENT_MIGRATE | Leave a file out with a reason (not once it is cut over) |
| POST `/document-migration/items/{id}/include` | AUDIT_DOCUMENT_MIGRATE | Put an excluded file back |

### Document migration, backfill and verification (0463)

| Endpoint | Authority | Notes |
|---|---|---|
| POST `/document-migration/copy` | AUDIT_DOCUMENT_MIGRATE | Copy the next batch (default 25, up to 100) of pending versions into the Documents service, in version order |
| POST `/document-migration/verify` | AUDIT_DOCUMENT_MIGRATE | Read the next batch of copied versions back and compare checksum, size and type with the source |
| POST `/document-migration/items/{id}/retry` | AUDIT_DOCUMENT_MIGRATE | Failed or held: back to pending. Failed its check: checked again, not copied again |
| POST `/document-migration/recover` | AUDIT_DOCUMENT_MIGRATE | Put back files stuck in copying for over fifteen minutes |
| POST `/document-migration/cutover` | AUDIT_DOCUMENT_MIGRATE | Serve the next batch (default 25, up to 100) of verified files from Documents; optional `engagementId` to pilot; each re-checked first |
| POST `/document-migration/rollback` | AUDIT_DOCUMENT_MIGRATE | Serve every cut-over file (or one engagement's) from the database again; copies stay in Documents |
| POST `/document-migration/items/{id}/rollback` | AUDIT_DOCUMENT_MIGRATE | Same for one file |
| GET `/document-migration/cleanup` | AUDIT_DOCUMENT_CLEANUP | Whether release is allowed, what blocks it, confirmations, eligible and released counts |
| POST `/document-migration/cleanup/retrieval-test` | AUDIT_DOCUMENT_CLEANUP | Read a random sample (default 25, up to 50) of cut-over files from Documents and compare checksums; a pass records the confirmation |
| POST `/document-migration/cleanup/confirm` | AUDIT_DOCUMENT_CLEANUP | Backup check or owner approval, with a required note; counts for 14 days |
| POST `/document-migration/cleanup/release` | AUDIT_DOCUMENT_CLEANUP | Blank the database copy of the next batch (default 25, up to 100) of eligible files; refused unless every condition is met |
| POST `/document-migration/items/{id}/restore` | AUDIT_DOCUMENT_CLEANUP | Put a released file's bytes back from Documents |

### Tier and limits (0468)

| Endpoint | Permission | What it does |
|---|---|---|
| GET `/api/v1/internal-audit/entitlements` | AUDIT_READ | Tier, limits, usage and status (warning at 80 and 100 percent), proposed price, next tier that fits |
| GET `/api/v1/admin/internal-audit/tenants/{tenantId}/entitlement` | platform administrator | Same, for one business |
| PUT `/api/v1/admin/internal-audit/tenants/{tenantId}/entitlement` | platform administrator | Set OFF, MONITOR or ENFORCE |

### AI guardrails (0471)

| Endpoint | Permission | What it does |
|---|---|---|
| GET `/api/v1/internal-audit/ai/settings` | AUDIT_AI_MANAGE | Whether AI is on, and the four readiness checks |
| PUT `/api/v1/internal-audit/ai/settings` | AUDIT_AI_MANAGE | Switch on or off; refused while a readiness check is unmet |
| POST `/api/v1/internal-audit/ai/check` | AUDIT_AI_USE | Would AI be allowed on this engagement for me; logged either way |
| GET `/api/v1/internal-audit/ai/requests` | AUDIT_AI_MANAGE | Latest requests, allowed and refused |
