# 13 — API reference (generated from the controllers)

Generated on 2026-12-10 from the `@RequestMapping`, `@GetMapping` and similar annotations and the `@PreAuthorize` rules in `api/` of both modules. Paths start with `/api/v1`. Authorities: `AP_READ`, `AP_MANAGE`, `AP_ADMIN` are `AUDITPRACTICE_READ`, `_MANAGE`, `_ADMIN`. `PORTAL_USER` is the external auditor's portal login. PUBLIC means no login: the confirmation answer page (a one-time token) and the auditor portal register and login.

How to read the Authority column: any one of the listed authorities is enough. Every firm-side method also calls `featureGuard.requireModule("auditpractice")` (the business must have the module) and reads the tenant from the login, never from the request. If this file and the code disagree, the code wins: re-run the generator (see 23-DEVELOPER-GUIDE).

The router in the front end is `/auditor-practice/:section?` (firm) and `/external-audit/:section?` (business). The auditor's own portal is `/auditor/portal`.

## Part A — Auditor Practice (the audit firm)

254 routes.

### AccessLog

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/access-log` | AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/access-log/exports` | AP_READ,AP_MANAGE,AP_ADMIN | exported |

### AccountMap

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/accounts` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/accounts` | AP_MANAGE,AP_ADMIN | add |
| POST | `/audit-practice/engagements/{id}/accounts/import` | AP_MANAGE,AP_ADMIN | importLines |
| PUT | `/audit-practice/engagements/{id}/accounts/{accountId}` | AP_MANAGE,AP_ADMIN | change |
| DELETE | `/audit-practice/engagements/{id}/accounts/{accountId}` | AP_MANAGE,AP_ADMIN | remove |

### AuditPractice

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/firm` | AP_READ,AP_MANAGE,AP_ADMIN | firm |
| PUT | `/audit-practice/firm` | AP_ADMIN | saveFirm |
| GET | `/audit-practice/offices` | AP_READ,AP_MANAGE,AP_ADMIN | offices |
| POST | `/audit-practice/offices` | AP_MANAGE,AP_ADMIN | createOffice |
| PUT | `/audit-practice/offices/{id}` | AP_MANAGE,AP_ADMIN | updateOffice |
| GET | `/audit-practice/members` | AP_READ,AP_MANAGE,AP_ADMIN | members |
| POST | `/audit-practice/members` | AP_ADMIN | addMember |
| PUT | `/audit-practice/members/{id}/active` | AP_ADMIN | memberActive |
| GET | `/audit-practice/users` | AP_ADMIN | users |
| GET | `/audit-practice/clients` | AP_READ,AP_MANAGE,AP_ADMIN | clients |
| POST | `/audit-practice/clients` | AP_MANAGE,AP_ADMIN | createClient |
| GET | `/audit-practice/clients/{id}` | AP_READ,AP_MANAGE,AP_ADMIN | client |
| PUT | `/audit-practice/clients/{id}` | AP_MANAGE,AP_ADMIN | updateClient |
| POST | `/audit-practice/clients/{id}/entities` | AP_MANAGE,AP_ADMIN | addEntity |
| PUT | `/audit-practice/entities/{id}` | AP_MANAGE,AP_ADMIN | updateEntity |
| POST | `/audit-practice/clients/{id}/contacts` | AP_MANAGE,AP_ADMIN | addContact |
| PUT | `/audit-practice/contacts/{id}` | AP_MANAGE,AP_ADMIN | updateContact |

### Checklist

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/checklists` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| GET | `/audit-practice/engagements/{id}/checklists/{iid}/history` | AP_READ,AP_MANAGE,AP_ADMIN | history |
| POST | `/audit-practice/engagements/{id}/checklists` | AP_MANAGE,AP_ADMIN | add |
| PUT | `/audit-practice/engagements/{id}/checklists/{iid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/checklists/{iid}/resolve` | AP_MANAGE,AP_ADMIN | resolve |
| POST | `/audit-practice/engagements/{id}/checklists/{iid}/reopen` | AP_MANAGE,AP_ADMIN | reopen |

### ClientLink

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/clients/{id}/links` | AP_READ,AP_MANAGE,AP_ADMIN | links |
| POST | `/audit-practice/clients/{id}/links` | AP_MANAGE,AP_ADMIN | invite |
| POST | `/audit-practice/clients/{id}/links/redeem/lookup` | AP_MANAGE,AP_ADMIN | redeemLookup |
| POST | `/audit-practice/clients/{id}/links/redeem` | AP_MANAGE,AP_ADMIN | redeem |
| POST | `/audit-practice/clients/{id}/links/{lid}/cancel` | AP_MANAGE,AP_ADMIN | cancel |
| POST | `/audit-practice/clients/{id}/links/{lid}/end` | AP_MANAGE,AP_ADMIN | end |
| GET | `/audit-practice/clients/{id}/shared` | AP_READ,AP_MANAGE,AP_ADMIN | shared |
| GET | `/audit-practice/business/firm-links` | EXTERNAL_AUDIT_INVITE | mine |
| GET | `/audit-practice/business/firm-invites` | EXTERNAL_AUDIT_INVITE | myInvites |
| POST | `/audit-practice/business/firm-invites` | EXTERNAL_AUDIT_INVITE | startLink |
| POST | `/audit-practice/business/firm-invites/{iid}/cancel` | EXTERNAL_AUDIT_INVITE | cancelInvite |
| POST | `/audit-practice/business/firm-links/lookup` | EXTERNAL_AUDIT_INVITE | lookup |
| POST | `/audit-practice/business/firm-links/accept` | EXTERNAL_AUDIT_INVITE | accept |
| POST | `/audit-practice/business/firm-links/{lid}/end` | EXTERNAL_AUDIT_INVITE | endMine |

### Communication

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/communications` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/communications` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/communications/{cid}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/communications/{cid}` | AP_MANAGE,AP_ADMIN | delete |
| POST | `/audit-practice/engagements/{id}/communications/{cid}/points` | AP_MANAGE,AP_ADMIN | addPoint |
| PUT | `/audit-practice/engagements/{id}/communications/{cid}/points/{pid}` | AP_MANAGE,AP_ADMIN | editPoint |
| DELETE | `/audit-practice/engagements/{id}/communications/{cid}/points/{pid}` | AP_MANAGE,AP_ADMIN | removePoint |
| POST | `/audit-practice/engagements/{id}/communications/{cid}/issue` | AP_MANAGE,AP_ADMIN | issue |
| POST | `/audit-practice/engagements/{id}/communications/{cid}/points/{pid}/response` | AP_MANAGE,AP_ADMIN | response |
| POST | `/audit-practice/engagements/{id}/communications/{cid}/points/{pid}/resolve` | AP_MANAGE,AP_ADMIN | resolve |
| POST | `/audit-practice/engagements/{id}/communications/{cid}/points/{pid}/reopen` | AP_MANAGE,AP_ADMIN | reopen |

### Confirmation

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/confirmations` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/confirmations` | AP_MANAGE,AP_ADMIN | add |
| PUT | `/audit-practice/engagements/{id}/confirmations/{cid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/confirmations/{cid}/send` | AP_MANAGE,AP_ADMIN | send |
| POST | `/audit-practice/engagements/{id}/confirmations/{cid}/reply` | AP_MANAGE,AP_ADMIN | reply |
| POST | `/audit-practice/engagements/{id}/confirmations/{cid}/no-reply` | AP_MANAGE,AP_ADMIN | noReply |
| POST | `/audit-practice/engagements/{id}/confirmations/{cid}/cancel` | AP_MANAGE,AP_ADMIN | cancel |

### ConfirmationLink

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/{cid}` | AP_MANAGE,AP_ADMIN | create |
| POST | `/{cid}/{lid}/revoke` | AP_MANAGE,AP_ADMIN | revoke |
| POST | `/{cid}/responses/{rid}` | AP_MANAGE,AP_ADMIN | review |
| GET | `/audit-practice/public/confirmations/{token}` | PUBLIC | view |
| POST | `/audit-practice/public/confirmations/{token}` | PUBLIC | answer |

### Engagement

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| GET | `/audit-practice/engagements/{id}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/engagements` | AP_MANAGE,AP_ADMIN | create |
| POST | `/audit-practice/engagements/{id}/acceptance` | AP_MANAGE,AP_ADMIN | submit |
| POST | `/audit-practice/engagements/{id}/acceptance/decision` | AP_MANAGE,AP_ADMIN | decide |
| POST | `/audit-practice/engagements/{id}/team` | AP_MANAGE,AP_ADMIN | addTeam |
| DELETE | `/audit-practice/engagements/{id}/team/{teamId}` | AP_MANAGE,AP_ADMIN | removeTeam |
| POST | `/audit-practice/engagements/{id}/independence` | AP_READ,AP_MANAGE,AP_ADMIN | declare |
| POST | `/audit-practice/engagements/{id}/team/{teamId}/independence-resolution` | AP_MANAGE,AP_ADMIN | resolve |
| POST | `/audit-practice/engagements/{id}/roll-forward` | AP_MANAGE,AP_ADMIN | roll |
| POST | `/audit-practice/engagements/{id}/status` | AP_MANAGE,AP_ADMIN | status |

### EngagementWork

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/letters` | AP_READ,AP_MANAGE,AP_ADMIN | letters |
| POST | `/audit-practice/engagements/{id}/letters` | AP_MANAGE,AP_ADMIN | newLetter |
| PUT | `/audit-practice/engagements/{id}/letters/{letterId}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/letters/{letterId}` | AP_MANAGE,AP_ADMIN | remove |
| POST | `/audit-practice/engagements/{id}/letters/{letterId}/issue` | AP_MANAGE,AP_ADMIN | issue |
| POST | `/audit-practice/engagements/{id}/letters/{letterId}/signed` | AP_MANAGE,AP_ADMIN | signed |
| GET | `/audit-practice/engagements/{id}/time` | AP_READ,AP_MANAGE,AP_ADMIN | time |
| PUT | `/audit-practice/engagements/{id}/budget` | AP_MANAGE,AP_ADMIN | budget |
| POST | `/audit-practice/engagements/{id}/time` | AP_READ,AP_MANAGE,AP_ADMIN | log |
| DELETE | `/audit-practice/engagements/{id}/time/{entryId}` | AP_READ,AP_MANAGE,AP_ADMIN | removeTime |

### EvidenceFile

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/evidence-files` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/evidence-filesmultipart/form-data` | AP_MANAGE,AP_ADMIN | upload |
| GET | `/audit-practice/engagements/{id}/evidence-files/{fid}/download` | AP_READ,AP_MANAGE,AP_ADMIN | download |

### Export

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/export` | AP_MANAGE,AP_ADMIN | download |

### FileAssembly

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/file-assembly` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/file-assembly` | AP_MANAGE,AP_ADMIN | record |
| POST | `/audit-practice/engagements/{id}/file-assembly/extend` | AP_MANAGE,AP_ADMIN | extend |
| POST | `/audit-practice/engagements/{id}/file-assembly/changes` | AP_MANAGE,AP_ADMIN | change |

### Flux

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/flux` | AP_READ,AP_MANAGE,AP_ADMIN | flux |
| GET | `/audit-practice/engagements/{id}/flux/history` | AP_READ,AP_MANAGE,AP_ADMIN | history |
| PUT | `/audit-practice/engagements/{id}/flux/settings` | AP_MANAGE,AP_ADMIN | settings |
| POST | `/audit-practice/engagements/{id}/flux/explanations` | AP_MANAGE,AP_ADMIN | explain |

### GroupComponent

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/components` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/components` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/components/{cid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/components/{cid}/instruct` | AP_MANAGE,AP_ADMIN | instruct |
| POST | `/audit-practice/engagements/{id}/components/{cid}/response` | AP_MANAGE,AP_ADMIN | respond |
| POST | `/audit-practice/engagements/{id}/components/{cid}/withdraw` | AP_MANAGE,AP_ADMIN | withdraw |

### Inspection

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/inspection` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| GET | `/audit-practice/inspection/trends` | AP_READ,AP_MANAGE,AP_ADMIN | trends |

### Irregularity

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/irregularities` | AP_READ,AP_MANAGE,AP_ADMIN | open |
| GET | `/audit-practice/engagements/{id}/irregularities` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/irregularities` | AP_MANAGE,AP_ADMIN | create |
| POST | `/audit-practice/irregularities/{rid}/conclude` | AP_MANAGE,AP_ADMIN | conclude |
| POST | `/audit-practice/irregularities/{rid}/first-report` | AP_MANAGE,AP_ADMIN | first |
| POST | `/audit-practice/irregularities/{rid}/board-notice` | AP_MANAGE,AP_ADMIN | board |
| POST | `/audit-practice/irregularities/{rid}/second-report` | AP_MANAGE,AP_ADMIN | second |

### JointAudit

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/joint-audit` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| PUT | `/audit-practice/engagements/{id}/joint-audit` | AP_MANAGE,AP_ADMIN | arrangement |
| POST | `/audit-practice/engagements/{id}/joint-audit/firms` | AP_MANAGE,AP_ADMIN | addFirm |
| DELETE | `/audit-practice/engagements/{id}/joint-audit/firms/{fid}` | AP_MANAGE,AP_ADMIN | removeFirm |
| POST | `/audit-practice/engagements/{id}/joint-audit/allocations` | AP_MANAGE,AP_ADMIN | addAllocation |
| DELETE | `/audit-practice/engagements/{id}/joint-audit/allocations/{aid}` | AP_MANAGE,AP_ADMIN | removeAllocation |
| POST | `/audit-practice/engagements/{id}/joint-audit/cross-reviews` | AP_MANAGE,AP_ADMIN | addCrossReview |
| POST | `/audit-practice/engagements/{id}/joint-audit/differences` | AP_MANAGE,AP_ADMIN | addDifference |
| POST | `/audit-practice/engagements/{id}/joint-audit/differences/{did}/close` | AP_MANAGE,AP_ADMIN | closeDifference |

### Journal

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/journals` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/journals` | AP_MANAGE,AP_ADMIN | importListing |
| POST | `/audit-practice/engagements/{id}/journals/{jid}/run` | AP_READ,AP_MANAGE,AP_ADMIN | run |
| GET | `/audit-practice/engagements/{id}/journals/{jid}/analysis` | AP_READ,AP_MANAGE,AP_ADMIN | analysis |
| POST | `/audit-practice/engagements/{id}/journals/{jid}/to-sample` | AP_MANAGE,AP_ADMIN | toSample |

### Methodology

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/methodology` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/methodology` | AP_MANAGE,AP_ADMIN | create |
| POST | `/audit-practice/methodology/starters` | AP_MANAGE,AP_ADMIN | starters |
| GET | `/audit-practice/methodology/{id}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/methodology/{id}/versions` | AP_MANAGE,AP_ADMIN | newVersion |
| PUT | `/audit-practice/methodology/{id}/versions/{versionId}/body` | AP_MANAGE,AP_ADMIN | body |
| POST | `/audit-practice/methodology/{id}/versions/{versionId}/procedures` | AP_MANAGE,AP_ADMIN | addProcedure |
| DELETE | `/audit-practice/methodology/{id}/versions/{versionId}/procedures/{procedureId}` | AP_MANAGE,AP_ADMIN | removeProcedure |
| POST | `/audit-practice/methodology/{id}/versions/{versionId}/publish` | AP_MANAGE,AP_ADMIN | publish |
| DELETE | `/audit-practice/methodology/{id}/versions/{versionId}` | AP_MANAGE,AP_ADMIN | removeDraft |

### Misstatement

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/misstatements` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| GET | `/audit-practice/engagements/{id}/misstatements/{mid}/history` | AP_READ,AP_MANAGE,AP_ADMIN | history |
| POST | `/audit-practice/engagements/{id}/misstatements` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/misstatements/{mid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/misstatements/{mid}/resolve` | AP_MANAGE,AP_ADMIN | resolve |
| POST | `/audit-practice/engagements/{id}/misstatements/{mid}/reopen` | AP_MANAGE,AP_ADMIN | reopen |

### Pbc

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/pbc` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/pbc/items` | AP_MANAGE,AP_ADMIN | add |
| PUT | `/audit-practice/engagements/{id}/pbc/items/{itemId}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/pbc/items/{itemId}/status` | AP_MANAGE,AP_ADMIN | move |
| GET | `/audit-practice/engagements/{id}/pbc/items/{itemId}/history` | AP_READ,AP_MANAGE,AP_ADMIN | history |
| POST | `/audit-practice/engagements/{id}/pbc/evidence` | AP_MANAGE,AP_ADMIN | addEvidence |
| DELETE | `/audit-practice/engagements/{id}/pbc/evidence/{evidenceId}` | AP_MANAGE,AP_ADMIN | removeEvidence |

### Planning

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/materiality` | AP_READ,AP_MANAGE,AP_ADMIN | materiality |
| POST | `/audit-practice/engagements/{id}/materiality` | AP_MANAGE,AP_ADMIN | setMateriality |
| POST | `/audit-practice/engagements/{id}/materiality/{versionId}/approve` | AP_MANAGE,AP_ADMIN | approve |
| GET | `/audit-practice/engagements/{id}/risks` | AP_READ,AP_MANAGE,AP_ADMIN | risks |
| POST | `/audit-practice/engagements/{id}/risks` | AP_MANAGE,AP_ADMIN | addRisk |
| PUT | `/audit-practice/engagements/{id}/risks/{riskId}` | AP_MANAGE,AP_ADMIN | changeRisk |
| DELETE | `/audit-practice/engagements/{id}/risks/{riskId}` | AP_MANAGE,AP_ADMIN | removeRisk |
| GET | `/audit-practice/engagements/{id}/risks/history` | AP_READ,AP_MANAGE,AP_ADMIN | history |

### Profile

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/clients/{id}/profile` | AP_READ,AP_MANAGE,AP_ADMIN | client |
| PUT | `/audit-practice/clients/{id}/profile` | AP_MANAGE,AP_ADMIN | saveClient |
| GET | `/audit-practice/engagements/{id}/profile` | AP_READ,AP_MANAGE,AP_ADMIN | engagement |
| PUT | `/audit-practice/engagements/{id}/profile` | AP_MANAGE,AP_ADMIN | saveEngagement |

### Programme

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/programmes` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/programmes` | AP_MANAGE,AP_ADMIN | add |
| DELETE | `/audit-practice/engagements/{id}/programmes/{programmeId}` | AP_MANAGE,AP_ADMIN | remove |
| PUT | `/audit-practice/engagements/{id}/programmes/steps/{stepId}` | AP_MANAGE,AP_ADMIN | step |

### QualityManagement

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/quality` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/quality/risks` | AP_MANAGE,AP_ADMIN | addRisk |
| PUT | `/audit-practice/quality/risks/{id}` | AP_MANAGE,AP_ADMIN | editRisk |
| POST | `/audit-practice/quality/risks/{id}/retire` | AP_MANAGE,AP_ADMIN | retireRisk |
| POST | `/audit-practice/quality/risks/{id}/responses` | AP_MANAGE,AP_ADMIN | addResponse |
| PUT | `/audit-practice/quality/responses/{id}` | AP_MANAGE,AP_ADMIN | editResponse |
| POST | `/audit-practice/quality/responses/{id}/retire` | AP_MANAGE,AP_ADMIN | retireResponse |
| POST | `/audit-practice/quality/responses/{id}/checks` | AP_MANAGE,AP_ADMIN | addCheck |
| POST | `/audit-practice/quality/deficiencies` | AP_MANAGE,AP_ADMIN | addDeficiency |
| POST | `/audit-practice/quality/deficiencies/{id}/remediate` | AP_MANAGE,AP_ADMIN | remediate |
| POST | `/audit-practice/quality/deficiencies/{id}/close` | AP_MANAGE,AP_ADMIN | close |

### QualityReview

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/quality-review` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/quality-review/points` | AP_MANAGE,AP_ADMIN | raise |
| POST | `/audit-practice/engagements/{id}/quality-review/points/{pid}/answer` | AP_MANAGE,AP_ADMIN | answer |
| POST | `/audit-practice/engagements/{id}/quality-review/points/{pid}/clear` | AP_MANAGE,AP_ADMIN | clear |
| POST | `/audit-practice/engagements/{id}/quality-review/points/{pid}/send-back` | AP_MANAGE,AP_ADMIN | sendBack |
| POST | `/audit-practice/engagements/{id}/quality-review/sign-off` | AP_MANAGE,AP_ADMIN | signOff |

### Release

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/releases` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/releases` | AP_MANAGE,AP_ADMIN | release |
| GET | `/audit-practice/business/firm-releases` | EXTERNAL_AUDIT_INVITE | mine |
| GET | `/audit-practice/business/firm-releases/{rid}` | EXTERNAL_AUDIT_INVITE | read |
| POST | `/audit-practice/business/firm-releases/{rid}/acknowledge` | EXTERNAL_AUDIT_INVITE | acknowledge |
| POST | `/audit-practice/business/firm-links/{lid}/requests` | EXTERNAL_AUDIT_INVITE | allowRequests |
| POST | `/audit-practice/business/firm-links/{lid}/releases` | EXTERNAL_AUDIT_INVITE | allow |

### Report

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/reports` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/reports` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/reports/{rid}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/reports/{rid}` | AP_MANAGE,AP_ADMIN | remove |
| POST | `/audit-practice/engagements/{id}/reports/{rid}/approve` | AP_MANAGE,AP_ADMIN | approve |
| POST | `/audit-practice/engagements/{id}/reports/{rid}/withdraw` | AP_MANAGE,AP_ADMIN | withdraw |
| POST | `/audit-practice/engagements/{id}/reports/{rid}/issue` | AP_MANAGE,AP_ADMIN | issue |

### Representation

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/representations` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/representations` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/representations/{rid}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/representations/{rid}` | AP_MANAGE,AP_ADMIN | remove |
| POST | `/audit-practice/engagements/{id}/representations/{rid}/request` | AP_MANAGE,AP_ADMIN | request |
| POST | `/audit-practice/engagements/{id}/representations/{rid}/received` | AP_MANAGE,AP_ADMIN | received |
| POST | `/audit-practice/engagements/{id}/representations/{rid}/declined` | AP_MANAGE,AP_ADMIN | declined |

### Sample

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/samples` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| GET | `/audit-practice/engagements/{id}/samples/{sid}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/engagements/{id}/samples` | AP_MANAGE,AP_ADMIN | create |
| POST | `/audit-practice/engagements/{id}/samples/select` | AP_MANAGE,AP_ADMIN | select |
| PUT | `/audit-practice/engagements/{id}/samples/{sid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/samples/{sid}/items` | AP_MANAGE,AP_ADMIN | addItems |
| DELETE | `/audit-practice/engagements/{id}/samples/{sid}/items/{itemId}` | AP_MANAGE,AP_ADMIN | removeItem |
| POST | `/audit-practice/engagements/{id}/samples/{sid}/items/{itemId}/result` | AP_MANAGE,AP_ADMIN | test |
| POST | `/audit-practice/engagements/{id}/samples/{sid}/complete` | AP_MANAGE,AP_ADMIN | complete |

### SecurityIncident

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/security-incidents` | AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/security-incidents` | AP_MANAGE,AP_ADMIN | create |
| POST | `/audit-practice/security-incidents/{id}/assess` | AP_MANAGE,AP_ADMIN | assess |
| POST | `/audit-practice/security-incidents/{id}/notified` | AP_MANAGE,AP_ADMIN | notified |
| POST | `/audit-practice/security-incidents/{id}/status` | AP_MANAGE,AP_ADMIN | move |

### Statement

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/statement-lines` | AP_READ,AP_MANAGE,AP_ADMIN | lines |
| POST | `/audit-practice/engagements/{id}/statement-lines` | AP_MANAGE,AP_ADMIN | add |
| PUT | `/audit-practice/engagements/{id}/statement-lines/{lid}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/statement-lines/{lid}` | AP_MANAGE,AP_ADMIN | remove |
| GET | `/audit-practice/engagements/{id}/statements` | AP_READ,AP_MANAGE,AP_ADMIN | draft |

### TieOut

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/tick-marks` | AP_READ,AP_MANAGE,AP_ADMIN | ticks |
| POST | `/audit-practice/tick-marks` | AP_MANAGE,AP_ADMIN | addTick |
| POST | `/audit-practice/tick-marks/{tid}/active` | AP_MANAGE,AP_ADMIN | tickActive |
| GET | `/audit-practice/engagements/{id}/tieouts` | AP_READ,AP_MANAGE,AP_ADMIN | overview |
| POST | `/audit-practice/engagements/{id}/tieouts` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/tieouts/{tid}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/engagements/{id}/tieouts/{tid}` | AP_MANAGE,AP_ADMIN | delete |

### TimeReport

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/time-report` | AP_MANAGE,AP_ADMIN | report |

### Transparency

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/transparency` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/transparency` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/transparency/{id}` | AP_MANAGE,AP_ADMIN | edit |
| DELETE | `/audit-practice/transparency/{id}` | AP_MANAGE,AP_ADMIN | remove |
| POST | `/audit-practice/transparency/{id}/approve` | AP_MANAGE,AP_ADMIN | approve |
| POST | `/audit-practice/transparency/{id}/withdraw` | AP_MANAGE,AP_ADMIN | withdraw |
| POST | `/audit-practice/transparency/{id}/publish` | AP_MANAGE,AP_ADMIN | publish |

### TrialBalance

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/trial-balances` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| GET | `/audit-practice/engagements/{id}/trial-balances/{tid}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/engagements/{id}/trial-balances` | AP_MANAGE,AP_ADMIN | importTb |
| GET | `/audit-practice/engagements/{id}/lead-schedule` | AP_READ,AP_MANAGE,AP_ADMIN | lead |

### Workpaper

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/workpapers` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| GET | `/audit-practice/engagements/{id}/workpapers/{wid}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/engagements/{id}/workpapers` | AP_MANAGE,AP_ADMIN | create |
| PUT | `/audit-practice/engagements/{id}/workpapers/{wid}` | AP_MANAGE,AP_ADMIN | edit |
| POST | `/audit-practice/engagements/{id}/workpapers/{wid}/status` | AP_MANAGE,AP_ADMIN | move |
| DELETE | `/audit-practice/engagements/{id}/workpapers/{wid}` | AP_MANAGE,AP_ADMIN | remove |
| POST | `/audit-practice/engagements/{id}/workpapers/{wid}/notes` | AP_MANAGE,AP_ADMIN | raise |
| POST | `/audit-practice/engagements/{id}/workpapers/{wid}/notes/{noteId}/respond` | AP_MANAGE,AP_ADMIN | respond |
| POST | `/audit-practice/engagements/{id}/workpapers/{wid}/notes/{noteId}/clear` | AP_MANAGE,AP_ADMIN | clear |

## Part B — External Audit (the audited business) and the auditor portal

57 routes.

### AuditQuery

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditors/queries` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | list |
| GET | `/auditors/queries/{id}` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | detail |
| POST | `/auditors/queries/{id}/answer` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | answer |
| POST | `/auditors/queries/{id}/link` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | link |

### AuditShare

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditors/shares` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,EXTERNAL_AUDIT_SHARE,AUDIT_MANAGE,AUDIT_ADMIN | list |
| POST | `/auditors/shares` | EXTERNAL_AUDIT_SHARE,AUDIT_EXTERNAL_SHARE,AUDIT_ADMIN | share |
| POST | `/auditors/shares/{id}/withdraw` | EXTERNAL_AUDIT_SHARE,AUDIT_EXTERNAL_SHARE,AUDIT_ADMIN | withdraw |

### Auditor

| Method | Path | Authority | Handler |
|---|---|---|---|
| POST | `/auditors/invite` | EXTERNAL_AUDIT_INVITE | invite |
| GET | `/auditors` | EXTERNAL_AUDIT_INVITE | list |
| POST | `/auditors/{id}/expiry` | EXTERNAL_AUDIT_INVITE | changeExpiry |
| POST | `/auditors/{id}/resend` | EXTERNAL_AUDIT_INVITE | resend |
| POST | `/auditors/{id}/revoke` | EXTERNAL_AUDIT_INVITE | revoke |

### AuditorEvidenceRequest

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditor/portal/tenants/{tenantId}/evidence-requests` | PORTAL_USER | list |
| GET | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}` | PORTAL_USER | detail |
| POST | `/auditor/portal/tenants/{tenantId}/evidence-requests` | PORTAL_USER | create |
| POST | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}/comments` | PORTAL_USER | comment |
| POST | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}/approve` | PORTAL_USER | approve |
| POST | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}/reject` | PORTAL_USER | reject |
| POST | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}/cancel` | PORTAL_USER | cancel |
| GET | `/auditor/portal/tenants/{tenantId}/evidence-requests/{id}/files/{evidenceId}` | PORTAL_USER | download |

### AuditorPortalAuth

| Method | Path | Authority | Handler |
|---|---|---|---|
| POST | `/auditor/portal/auth/register` | PUBLIC | register |
| POST | `/auditor/portal/auth/accept-invite` | PORTAL_USER | acceptInvite |
| POST | `/auditor/portal/auth/login` | PUBLIC | login |

### AuditorPortalData

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditor/portal/tenants` | PORTAL_USER | getMyTenants |
| GET | `/auditor/portal/tenants/{tenantId}/evidence` | PORTAL_USER | getEvidence |
| GET | `/auditor/portal/tenants/{tenantId}/control-exceptions` | PORTAL_USER | getControlExceptions |
| GET | `/auditor/portal/tenants/{tenantId}/internal-audit-findings` | PORTAL_USER | getSharedFindings |

### AuditorQuery

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditor/portal/tenants/{tenantId}/queries` | PORTAL_USER | list |
| GET | `/auditor/portal/tenants/{tenantId}/queries/{id}` | PORTAL_USER | detail |
| POST | `/auditor/portal/tenants/{tenantId}/queries` | PORTAL_USER | raise |
| POST | `/auditor/portal/tenants/{tenantId}/queries/{id}/follow-up` | PORTAL_USER | followUp |
| POST | `/auditor/portal/tenants/{tenantId}/queries/{id}/resolve` | PORTAL_USER | resolve |
| POST | `/auditor/portal/tenants/{tenantId}/queries/{id}/withdraw` | PORTAL_USER | withdraw |

### EvidenceRequest

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditors/evidence-requests` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | list |
| GET | `/auditors/evidence-requests/{id}` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | detail |
| POST | `/auditors/evidence-requests` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | create |
| POST | `/auditors/evidence-requests/{id}/assign` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | assign |
| POST | `/auditors/evidence-requests/{id}/comments` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | comment |
| POST | `/auditors/evidence-requests/{id}/submit` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | submit |
| POST | `/auditors/evidence-requests/{id}/not-available` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | notAvailable |
| POST | `/auditors/evidence-requests/{id}/cancel` | EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | cancel |
| GET | `/auditors/evidence-requests/{id}/files/{evidenceId}` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | download |

### ExternalAuditDashboard

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditors/dashboard` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_MANAGE,AUDIT_MANAGE,AUDIT_ADMIN | get |

### ExternalAuditEngagement

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/auditors/engagements` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | list |
| POST | `/auditors/engagements` | EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | create |
| PUT | `/auditors/engagements/{id}` | EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | update |
| POST | `/auditors/engagements/{id}/start` | EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | start |
| POST | `/auditors/engagements/{id}/complete` | EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | complete |
| POST | `/auditors/engagements/{id}/archive` | EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | archive |
| GET | `/auditors/engagements/{id}/manifest` | EXTERNAL_AUDIT_READ,EXTERNAL_AUDIT_ENGAGEMENT_MANAGE,EXTERNAL_AUDIT_INVITE | manifest |

### FirmRequestBridge

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/audit-practice/engagements/{id}/client-requests` | AP_READ,AP_MANAGE,AP_ADMIN | list |
| POST | `/audit-practice/engagements/{id}/client-requests/{item}` | AP_MANAGE,AP_ADMIN | send |
| GET | `/audit-practice/engagements/{id}/client-requests/{item}` | AP_READ,AP_MANAGE,AP_ADMIN | detail |
| POST | `/audit-practice/engagements/{id}/client-requests/{item}/approve` | AP_MANAGE,AP_ADMIN | approve |
| POST | `/audit-practice/engagements/{id}/client-requests/{item}/send-back` | AP_MANAGE,AP_ADMIN | sendBack |
| POST | `/audit-practice/engagements/{id}/client-requests/{item}/comments` | AP_MANAGE,AP_ADMIN | comment |
| GET | `/audit-practice/engagements/{id}/client-requests/{item}/files/{evidenceId}` | AP_READ,AP_MANAGE,AP_ADMIN | download |
