# Security permission split: proposal (BUILT in patch 0782)

Date: 17 Dec 2026. **Approved as written, with the token-version bump, and built in 0782** (server only; the web screens follow). Where the build differs from this text, `SECURITY_CHANGELOG.md` entry 0782 says so: armoury admin goes to holders of MANAGE or ADMIN; write API keys keep the eight MANAGE-derived permissions but get neither billing nor armoury admin; the three-way conflict became a pair; the existing templates were updated.

## What it does

Today `SECURITY_MANAGE` covers 151 routes: rostering, incidents, control room, sites, patrols, portal, guard records and more. The plan wants 18 permissions. This proposal adds **10** in one step, taking routes only from `SECURITY_MANAGE` (and, for billing and armoury admin, `SECURITY_ADMIN`). It is the same method as V845 and V846.

**Day one, nothing changes:** the migration gives each new permission to every role that holds the permission the route used to ask for. Owners can then narrow roles. The roles later in this document are *templates* to start from, not forced.

**One thing to know:** people already signed in hold tokens that predate the new permissions, so their routes would answer 403 until they sign in again. The migration can bump each tenant's token version so everyone signs in again at once (the mechanism from V591); the guard app's own tokens are separate and unaffected. Your call, below.

## The ten new permissions and the routes that move

### `SECURITY_ATTENDANCE_OVERRIDE` (8 routes)
Sensitive. Staff-side routes that open or close a guard's session or change hours **using claims in the request** (PIN verified, geofence OK come from the caller, not the server). This is the ghost-guard route. Reason required later (P1).

| Route | Was | Controller.method |
|---|---|---|
| POST /sessions/open | SECURITY_MANAGE | DeviceSessionController.openSession |
| POST /sessions/{sessionId}/close | SECURITY_MANAGE | DeviceSessionController.closeSession |
| POST /sessions/{sessionId}/force-close | SECURITY_MANAGE | DeviceSessionController.forceCloseSession |
| POST /sessions/{sessionId}/location | SECURITY_MANAGE | DeviceSessionController.recordLocationPing |
| POST /sessions/{sessionId}/resources/checkout | SECURITY_MANAGE | DeviceSessionController.checkoutResource |
| POST /sessions/resources/{custodyId}/return | SECURITY_MANAGE | DeviceSessionController.returnResource |
| POST /shifts/{id}/dismiss-no-show | SECURITY_MANAGE | ShiftController.dismissNoShow |
| POST /shifts/{id}/close-overtime | SECURITY_MANAGE | ShiftController.closeOvertime |

### `SECURITY_ROSTER_MANAGE` (18 routes)
Build and change shifts, rotations, coverage rules and working-time policy; approve or reject swaps.

| Route | Was | Controller.method |
|---|---|---|
| POST /sites/{siteId}/coverage-posts | SECURITY_MANAGE | CoverageController.addPost |
| DELETE /sites/{siteId}/coverage-posts/{postId} | SECURITY_MANAGE | CoverageController.removePost |
| POST /rotations | SECURITY_MANAGE | RotationController.createPattern |
| PUT /rotations/{id} | SECURITY_MANAGE | RotationController.updatePattern |
| DELETE /rotations/{id} | SECURITY_MANAGE | RotationController.deactivatePattern |
| POST /rotations/assignments | SECURITY_MANAGE | RotationController.assignGuard |
| DELETE /rotations/assignments/{assignmentId} | SECURITY_MANAGE | RotationController.endAssignment |
| POST /rotations/generate | SECURITY_MANAGE | RotationController.generateSchedule |
| POST /shifts | SECURITY_MANAGE | ShiftController.createShift |
| PUT /shifts/{id} | SECURITY_MANAGE | ShiftController.updateShift |
| POST /shifts/{id}/start | SECURITY_MANAGE | ShiftController.startShift |
| POST /shifts/{id}/complete | SECURITY_MANAGE | ShiftController.completeShift |
| POST /shifts/{id}/cancel | SECURITY_MANAGE | ShiftController.cancelShift |
| POST /shifts/{id}/pull | SECURITY_MANAGE | ShiftController.pullFromSite |
| POST /shifts/swaps/{id}/approve | SECURITY_MANAGE | ShiftSwapController.approveSwap |
| POST /shifts/swaps/{id}/reject | SECURITY_MANAGE | ShiftSwapController.rejectSwap |
| POST /working-time-policies | SECURITY_MANAGE | WorkingTimePolicyController.add |
| PUT /guards/{guardId}/working-time-category | SECURITY_MANAGE | WorkingTimePolicyController.assign |

### `SECURITY_INCIDENT_MANAGE` (9 routes)
Create, assign, escalate, annotate incidents; occurrence book entries and signing.

| Route | Was | Controller.method |
|---|---|---|
| POST /incidents | SECURITY_MANAGE | IncidentController.createIncident |
| POST /incidents/{id}/acknowledge | SECURITY_MANAGE | IncidentController.acknowledge |
| POST /incidents/{id}/assign | SECURITY_MANAGE | IncidentController.assign |
| POST /incidents/{id}/escalate | SECURITY_MANAGE | IncidentController.escalate |
| POST /incidents/{id}/notes | SECURITY_MANAGE | IncidentController.note |
| POST /incidents/{id}/evidence | SECURITY_MANAGE | IncidentController.attach |
| DELETE /incidents/{id}/evidence/{evidenceId} | SECURITY_MANAGE | IncidentController.removeFile |
| POST /sites/{siteId}/occurrence-book/entries | SECURITY_MANAGE | OccurrenceBookController.supervisorEntry |
| POST /sites/{siteId}/occurrence-book/sign | SECURITY_MANAGE | OccurrenceBookController.sign |

### `SECURITY_INCIDENT_CLOSE` (2 routes)
Resolve and reopen incidents (a second pair of hands can be required later).

| Route | Was | Controller.method |
|---|---|---|
| POST /incidents/{id}/resolve | SECURITY_MANAGE | IncidentController.resolve |
| POST /incidents/{id}/reopen | SECURITY_MANAGE | IncidentController.reopen |

### `SECURITY_CONTROL_ROOM` (7 routes)
Alarm intake, triage, dispatch, duress.

| Route | Was | Controller.method |
|---|---|---|
| POST /alarm-events | SECURITY_MANAGE | ControlRoomController.ingest |
| POST /alarm-events/{id}/triage | SECURITY_MANAGE | ControlRoomController.triage |
| POST /alarm-events/{id}/false-alarm | SECURITY_MANAGE | ControlRoomController.markFalseAlarm |
| POST /alarm-events/{id}/dispatch | SECURITY_MANAGE | ControlRoomController.dispatch |
| POST /dispatches/{id}/arrive | SECURITY_MANAGE | ControlRoomController.recordArrival |
| PATCH /dispatches/{id}/resolve | SECURITY_MANAGE | ControlRoomController.resolveDispatch |
| POST /duress | SECURITY_MANAGE | ControlRoomController.triggerDuress |

### `SECURITY_PATROL_MANAGE` (4 routes)
Patrol routes and checkpoint administration.

| Route | Was | Controller.method |
|---|---|---|
| PATCH /checkpoints/{id} | SECURITY_MANAGE | CheckpointAdminController.update |
| POST /patrols/{id}/acknowledge | SECURITY_MANAGE | PatrolController.acknowledge |
| POST /patrol-routes | SECURITY_MANAGE | PatrolRouteController.createRoute |
| POST /patrol-routes/{routeId}/checkpoints | SECURITY_MANAGE | PatrolRouteController.addCheckpointToRoute |

### `SECURITY_SITE_MANAGE` (30 routes)
Sites, post orders, branches, regions, company zones.

| Route | Was | Controller.method |
|---|---|---|
| POST /branches | SECURITY_MANAGE | BranchController.createBranch |
| PUT /branches/{id} | SECURITY_MANAGE | BranchController.updateBranch |
| DELETE /branches/{id} | SECURITY_MANAGE | BranchController.deactivateBranch |
| GET /company-time-zone/preview | SECURITY_MANAGE | CompanyZoneController.preview |
| PUT /company-time-zone | SECURITY_MANAGE | CompanyZoneController.change |
| POST /contacts | SECURITY_MANAGE | PostOrderController.createContact |
| PUT /contacts/{id} | SECURITY_MANAGE | PostOrderController.updateContact |
| POST /contacts/{id}/deactivate | SECURITY_MANAGE | PostOrderController.deactivateContact |
| POST /sites/{siteId}/posts | SECURITY_MANAGE | PostOrderController.createPost |
| PUT /posts/{id} | SECURITY_MANAGE | PostOrderController.updatePost |
| POST /posts/{id}/deactivate | SECURITY_MANAGE | PostOrderController.deactivatePost |
| POST /sites/{siteId}/post-orders | SECURITY_MANAGE | PostOrderController.createDraft |
| PUT /post-orders/{id} | SECURITY_MANAGE | PostOrderController.updateDraft |
| POST /post-orders/{id}/publish | SECURITY_MANAGE | PostOrderController.publish |
| POST /post-orders/{id}/attachments | SECURITY_MANAGE | PostOrderController.addAttachment |
| POST /regions | SECURITY_MANAGE | RegionController.create |
| PUT /regions/{id} | SECURITY_MANAGE | RegionController.update |
| DELETE /regions/{id} | SECURITY_MANAGE | RegionController.delete |
| PUT /branches/{branchId}/region | SECURITY_MANAGE | RegionController.assign |
| POST /sites | SECURITY_MANAGE | SiteController.createSite |
| POST /sites/{id}/checkpoints | SECURITY_MANAGE | SiteController.addCheckpoint |
| POST /sites/{id}/terminate | SECURITY_MANAGE | SiteController.terminateSite |
| GET /sites/{siteId}/checkpoints/{checkpointId}/qr-payload | SECURITY_MANAGE | SiteController.getCheckpointQrPayload |
| PATCH /sites/{id}/branch | SECURITY_MANAGE | SiteController.assignBranch |
| PATCH /sites/{id}/qr-enforcement | SECURITY_MANAGE | SiteController.setQrEnforcement |
| PATCH /sites/{id}/clock-in-window | SECURITY_MANAGE | SiteController.setClockInWindow |
| POST /sites/{siteId}/checkpoints/{checkpointId}/qr-secret/regenerate | SECURITY_MANAGE | SiteController.regenerateCheckpointQr |
| GET /sites/{siteId}/checkpoints/{checkpointId}/qr-image | SECURITY_MANAGE | SiteController.getCheckpointQrImage |
| GET /sites/{siteId}/checkpoints/{checkpointId}/qr-pdf | SECURITY_MANAGE | SiteController.getCheckpointQrPdf |
| GET /sites/{siteId}/checkpoints/qr-sheet | SECURITY_MANAGE | SiteController.getSiteQrSheet |

### `SECURITY_BILLING_MANAGE` (10 routes)
Billing previews, invoice drafts, site rates. Today these ask for SECURITY_ADMIN.

| Route | Was | Controller.method |
|---|---|---|
| GET /sites/{siteId}/billing-preview | SECURITY_ADMIN | BillingPreviewController.preview |
| GET /invoice-drafts | SECURITY_ADMIN | InvoiceDraftController.listAll |
| GET /sites/{siteId}/invoice-drafts | SECURITY_ADMIN | InvoiceDraftController.list |
| GET /sites/{siteId}/invoice-drafts/{id} | SECURITY_ADMIN | InvoiceDraftController.get |
| POST /sites/{siteId}/invoice-drafts | SECURITY_ADMIN | InvoiceDraftController.create |
| POST /sites/{siteId}/invoice-drafts/{id}/approve | SECURITY_ADMIN | InvoiceDraftController.approve |
| POST /sites/{siteId}/invoice-drafts/{id}/void | SECURITY_ADMIN | InvoiceDraftController.voidDraft |
| GET /sites/{siteId}/rates | SECURITY_ADMIN | SiteRateController.list |
| POST /sites/{siteId}/rates | SECURITY_ADMIN | SiteRateController.add |
| POST /sites/{siteId}/rates/{rateId}/end | SECURITY_ADMIN | SiteRateController.end |

### `SECURITY_CLIENT_PORTAL_MANAGE` (10 routes)
Client portal links and monthly pack emails.

| Route | Was | Controller.method |
|---|---|---|
| GET /report-settings | SECURITY_MANAGE | MonthlyPackEmailController.contact |
| PUT /report-settings | SECURITY_MANAGE | MonthlyPackEmailController.setContact |
| GET /sites/{siteId}/report-recipients | SECURITY_MANAGE | MonthlyPackEmailController.list |
| POST /sites/{siteId}/report-recipients | SECURITY_MANAGE | MonthlyPackEmailController.add |
| DELETE /sites/{siteId}/report-recipients/{recipientId} | SECURITY_MANAGE | MonthlyPackEmailController.remove |
| POST /sites/{siteId}/monthly-pack/email | SECURITY_MANAGE | MonthlyPackEmailController.send |
| POST /sites/{id}/portal/generate | SECURITY_MANAGE | SecurityClientPortalController.generateToken |
| GET /sites/{id}/portal | SECURITY_MANAGE | SecurityClientPortalController.portalStatus |
| DELETE /sites/{id}/portal | SECURITY_MANAGE | SecurityClientPortalController.disablePortal |
| POST /sites/{id}/portal/send | SECURITY_MANAGE | SecurityClientPortalController.sendPortalLink |

### `SECURITY_ARMOURY_ADMIN` (6 routes)
Register firearms, licences, services, SAPS cases, lost reports, decommissioning. Issue and return stay with SECURITY_ARMOURY_ISSUE.

| Route | Was | Controller.method |
|---|---|---|
| POST /armoury | SECURITY_MANAGE | ArmouryController.register |
| PUT /armoury/{id}/license | SECURITY_MANAGE | ArmouryController.updateLicense |
| POST /armoury/{id}/service | SECURITY_MANAGE | ArmouryController.recordService |
| POST /armoury/{id}/saps-case | SECURITY_MANAGE | ArmouryController.recordSapsCase |
| POST /armoury/{id}/report-lost | SECURITY_ADMIN | ArmouryController.reportLost |
| POST /armoury/{id}/decommission | SECURITY_ADMIN | ArmouryController.decommission |

**104 routes move.** Routes not listed keep their current permission (guard app routes, payroll, integrations, armoury issue, screening, VIP, read routes, guard records, devices, SLA, reports).

## Pairs that one person should not hold (added to the existing conflict list)

| Pair | Why |
|---|---|
| ROSTER_MANAGE + ATTENDANCE_OVERRIDE + PAYROLL_APPROVE | one person could create a ghost guard, make them appear present, and approve the pay |
| ATTENDANCE_OVERRIDE + PAYROLL_MANAGE | the same, one step earlier |
| ARMOURY_ISSUE + ARMOURY_ADMIN | the person who issues a firearm could also record it lost or decommissioned |

The existing pairs stay (approve+pay, prepare+approve). Bank-detail management with payroll pay is already a named concern in the plan; it is added to the list too.

## New role templates (starting points, not forced)

| Template | Permissions |
|---|---|
| Site supervisor | READ, INCIDENT_MANAGE, ALERTS_RECEIVE |
| Operations manager | READ, ROSTER_MANAGE, INCIDENT_MANAGE, INCIDENT_CLOSE, PATROL_MANAGE, SITE_MANAGE, ALERTS_RECEIVE |
| Control room operator | READ, CONTROL_ROOM, INCIDENT_MANAGE, ALERTS_RECEIVE |
| Rostering officer | READ, ROSTER_MANAGE |
| Billing officer | READ, BILLING_MANAGE |
| Client services | READ, CLIENT_PORTAL_MANAGE |
| Armoury administrator | READ, ARMOURY_ADMIN |
The existing templates keep working. **Control room operator today holds SECURITY_MANAGE**, which after the split would still be everything on day one; the new template is the narrow one.

## What this proposal does not do

- It does not add `SECURITY_ROSTER_PUBLISH` (no publish step exists yet; it arrives with the roster optimiser).
- It does not add a reason requirement to attendance override. That is a behaviour change and comes as its own patch.
- It does not split guard records, devices, SLA, reports or screening further.
- Scopes (branch, region, site) are untouched.

## How it will be built (after your approval)

1. A migration `V1361` (the next free number must be checked at build time): new permissions with sensitivity and grantable-by, the grants above, optional token-version bump.
2. Each moved route changes its `@PreAuthorize`; nothing else about it changes.
3. New templates and the conflict pairs in `SecurityRoleTemplates`.
4. `SecurityPermissionSplitTest` fixes the exact route-to-permission table (the same style as the POS permission tests), plus the existing `SecurityRouteAuthorisationTest` and `AuthorityCatalogueCoverageTest` must pass.
5. The web screens that show permissions need a label for each new one. I will check what the permission screen reads from before writing.
