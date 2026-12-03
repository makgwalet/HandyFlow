# Recruitment Agency: API reference

Generated from the controllers on 3 December 2026 (154 endpoints in 25 controllers). Every response is wrapped as `{ success, message, data }`. All paths start with `/api/v1/recruitment-agency` unless shown in full. Every agency endpoint also checks that the tenant has the `recruitmentagency` module switched on (`FeatureGuard.requireModule`). "Admin always allowed" means `RECRUITMENTAGENCY_ADMIN` is accepted wherever another recruitment permission is.

Permission names in the table are short for `RECRUITMENTAGENCY_<NAME>`: Read, Manage, Admin, Candidate read (`CANDIDATE_READ`), CV, Placement manage (`PLACEMENT_MANAGE`), Billing manage (`BILLING_MANAGE`), Audit. Portal endpoints need a portal login (`PORTAL_USER`) and an active grant for the client or candidate in the path.

Errors: 400 (invalid input, IllegalArgument), 401, 403, 404 (not found, also used for "belongs to someone else"), 409 (state conflict, IllegalState), 429 (rate limited). Errors come as `{ success:false, message, code }`; the screens show `message`.


## Contents

- [AgreementFileController](#agreementfilecontroller) – Signed copy of a client agreement
- [ApplicationController](#applicationcontroller) – Applications: being considered for a role, screening, moving, submitting
- [AssessmentController](#assessmentcontroller) – Assessments and checks on a candidate
- [CandidateAccessController](#candidateaccesscontroller) – Agency side of candidate portal invites and role visibility
- [CandidateDataController](#candidatedatacontroller) – CV upload and erasure requests
- [CandidatePortalController](#candidateportalcontroller) – Candidate portal (signed-in candidates)
- [CandidateProfileController](#candidateprofilecontroller) – Candidate profile
- [ClientPlacementsController](#clientplacementscontroller) – Placements tab on the client page
- [ClientProfileController](#clientprofilecontroller) – Client profile, contacts, activity log
- [ComplianceController](#compliancecontroller) – Agreements, consent, submission settings
- [Controller](#controller) – The original module controller (RecruitmentAgencyController): agency profile, clients, requisitions, candidates, placements, invoices, payments, guarantees
- [CreditNoteController](#creditnotecontroller) – Credit notes
- [CvReadController](#cvreadcontroller) – Read a CV and suggest details
- [FeedbackController](#feedbackcontroller) – Client feedback on a candidate (agency side)
- [InterviewController](#interviewcontroller) – Interviews, results, invites, texts, message log
- [InterviewReplyController](#interviewreplycontroller) – Public interview reply page (no login)
- [MatchingController](#matchingcontroller) – Best matches for a role
- [PortalAuthController](#portalauthcontroller) – Client portal sign-up and sign-in
- [PortalDataController](#portaldatacontroller) – Client portal data: roles, candidates, timesheets, invoices, feedback
- [RefundController](#refundcontroller) – Refunds and replacement search
- [ReportController](#reportcontroller) – Dashboard, pipeline, roles, invoices, reports
- [RequisitionBriefController](#requisitionbriefcontroller) – Role brief and advert check
- [SavedSearchController](#savedsearchcontroller) – Saved candidate searches
- [TempController](#tempcontroller) – Temp staffing: assignments, timesheets, invoicing, payroll export
- [TimelineController](#timelinecontroller) – Candidate history timeline

## AgreementFileController

Signed copy of a client agreement

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| POST | `/agreements/{id}/signed-copy` | `upload` | Manage (Admin always allowed) |
| GET | `/agreements/{id}/signed-copy` | `download` | Read or Manage (Admin always allowed) |

## ApplicationController

Applications: being considered for a role, screening, moving, submitting

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/requisitions/{requisitionId}/applications` | `list` | Read or Manage (Admin always allowed) |
| POST | `/requisitions/{requisitionId}/applications` | `add` | Placement manage (Admin always allowed) |
| PUT | `/applications/{id}/screening` | `screen` | Placement manage (Admin always allowed) |
| POST | `/applications/{id}/move` | `move` | Placement manage (Admin always allowed) |
| POST | `/applications/{id}/submit` | `submit` | Placement manage (Admin always allowed) |

## AssessmentController

Assessments and checks on a candidate

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{candidateId}/assessments` | `list` | Candidate read (Admin always allowed) |
| POST | `/candidates/{candidateId}/assessments` | `create` | Manage (Admin always allowed) |
| PUT | `/assessments/{id}` | `update` | Manage (Admin always allowed) |
| POST | `/assessments/{id}/file` | `uploadFile` | Manage (Admin always allowed) |
| GET | `/assessments/{id}/file` | `downloadFile` | Candidate read (Admin always allowed) |

## CandidateAccessController

Agency side of candidate portal invites and role visibility

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{candidateId}/portal-access` | `list` | Read or Manage (Admin always allowed) |
| POST | `/candidates/{candidateId}/portal-access` | `invite` | Manage (Admin always allowed) |
| POST | `/candidate-portal-access/{grantId}/revoke` | `revoke` | Manage (Admin always allowed) |
| GET | `/requisitions/{id}/candidate-visibility` | `visibility` | Read or Manage (Admin always allowed) |
| PUT | `/requisitions/{id}/candidate-visibility` | `setVisibility` | Manage (Admin always allowed) |

## CandidateDataController

CV upload and erasure requests

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| POST | `/portal/candidate/{grantId}/cv` | `uploadMyCv` | Portal user (signed-in portal login) |
| POST | `/portal/candidate/{grantId}/erasure-request` | `askErasure` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/erasure-request` | `myErasure` | Portal user (signed-in portal login) |
| GET | `/erasure-requests` | `list` | Read or Manage (Admin always allowed) |
| POST | `/erasure-requests/{id}/complete` | `complete` | Manage (Admin always allowed) |
| POST | `/erasure-requests/{id}/refuse` | `refuse` | Manage (Admin always allowed) |

## CandidatePortalController

Candidate portal (signed-in candidates)

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| POST | `/portal/auth/candidate/register` | `register` | **Public** (no sign-in) |
| POST | `/portal/candidate/accept-invite` | `accept` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/agencies` | `agencies` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/profile` | `profile` | Portal user (signed-in portal login) |
| PUT | `/portal/candidate/{grantId}/profile` | `updateProfile` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/consent-statement` | `statement` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/consents` | `consents` | Portal user (signed-in portal login) |
| POST | `/portal/candidate/{grantId}/consents` | `give` | Portal user (signed-in portal login) |
| POST | `/portal/candidate/{grantId}/consents/{consentId}/withdraw` | `withdraw` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/applications` | `applications` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/roles` | `roles` | Portal user (signed-in portal login) |
| POST | `/portal/candidate/{grantId}/roles/{requisitionId}/apply` | `apply` | Portal user (signed-in portal login) |
| POST | `/portal/candidate/{grantId}/applications/{applicationId}/withdraw` | `withdrawApplication` | Portal user (signed-in portal login) |
| GET | `/portal/candidate/{grantId}/my-data` | `myData` | Portal user (signed-in portal login) |

## CandidateProfileController

Candidate profile

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{candidateId}/profile` | `profile` | Candidate read (Admin always allowed) |
| PUT | `/candidates/{candidateId}/profile` | `update` | Manage (Admin always allowed) |

## ClientPlacementsController

Placements tab on the client page

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/clients/{clientId}/placements` | `placements` | Read or Manage (Admin always allowed) |

## ClientProfileController

Client profile, contacts, activity log

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/clients/{clientId}/profile` | `profile` | Read or Manage (Admin always allowed) |
| PUT | `/clients/{clientId}/details` | `updateDetails` | Manage (Admin always allowed) |
| GET | `/clients/{clientId}/contacts` | `contacts` | Read or Manage (Admin always allowed) |
| POST | `/clients/{clientId}/contacts` | `addContact` | Manage (Admin always allowed) |
| PUT | `/clients/{clientId}/contacts/{contactId}` | `updateContact` | Manage (Admin always allowed) |
| DELETE | `/clients/{clientId}/contacts/{contactId}` | `removeContact` | Manage (Admin always allowed) |
| GET | `/clients/{clientId}/interactions` | `interactions` | Read or Manage (Admin always allowed) |
| POST | `/clients/{clientId}/interactions` | `logInteraction` | Manage (Admin always allowed) |

## ComplianceController

Agreements, consent, submission settings

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/clients/{clientId}/agreements` | `listAgreements` | Read or Manage (Admin always allowed) |
| POST | `/clients/{clientId}/agreements` | `createAgreement` | Manage (Admin always allowed) |
| PUT | `/agreements/{id}` | `updateAgreement` | Manage (Admin always allowed) |
| POST | `/agreements/{id}/activate` | `activateAgreement` | Manage (Admin always allowed) |
| POST | `/agreements/{id}/terminate` | `terminateAgreement` | Manage (Admin always allowed) |
| GET | `/consent-statement` | `consentStatement` | Read or Manage (Admin always allowed) |
| GET | `/candidates/{candidateId}/consents` | `listConsents` | Candidate read (Admin always allowed) |
| POST | `/candidates/{candidateId}/consents` | `recordConsent` | Manage (Admin always allowed) |
| POST | `/consents/{id}/withdraw` | `withdrawConsent` | Manage (Admin always allowed) |
| PUT | `/profile/submission-rules` | `updateSubmissionRules` | Manage (Admin always allowed) |

## Controller

The original module controller (RecruitmentAgencyController): agency profile, clients, requisitions, candidates, placements, invoices, payments, guarantees

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/profile` | `getProfile` | Read or Manage (Admin always allowed) |
| PUT | `/profile` | `upsertProfile` | Manage (Admin always allowed) |
| GET | `/clients` | `getClients` | Read or Manage (Admin always allowed) |
| GET | `/clients/{id}` | `getClient` | Read or Manage (Admin always allowed) |
| POST | `/clients` | `createClient` | Manage (Admin always allowed) |
| PUT | `/clients/{id}` | `updateClient` | Manage (Admin always allowed) |
| POST | `/clients/{id}/deactivate` | `deactivateClient` | Manage (Admin always allowed) |
| POST | `/clients/{id}/reactivate` | `reactivateClient` | Manage (Admin always allowed) |
| DELETE | `/clients/{id}` | `deleteClient` | Admin |
| POST | `/requisitions` | `createRequisition` | Manage (Admin always allowed) |
| GET | `/clients/{clientId}/requisitions` | `getRequisitionsForClient` | Read or Manage (Admin always allowed) |
| GET | `/requisitions/{id}` | `getRequisition` | Read or Manage (Admin always allowed) |
| POST | `/requisitions/{id}/cancel` | `cancelRequisition` | Manage (Admin always allowed) |
| POST | `/candidates` | `createCandidate` | Manage (Admin always allowed) |
| GET | `/candidates` | `searchCandidates` | Candidate read (Admin always allowed) |
| GET | `/candidates/counts` | `candidateCounts` | Candidate read (Admin always allowed) |
| POST | `/candidates/{id}/cv` | `uploadCv` | CV (Admin always allowed) |
| GET | `/candidates/{id}/cv` | `downloadCv` | CV (Admin always allowed) |
| GET | `/candidates/{id}/cv-access` | `getCvAccess` | Audit (Admin always allowed) |
| POST | `/requisitions/{requisitionId}/submit-candidate` | `submitCandidate` | Placement manage (Admin always allowed) |
| GET | `/requisitions/{requisitionId}/placements` | `getPlacements` | Read or Manage (Admin always allowed) |
| POST | `/placements/{id}/advance-stage` | `advanceStage` | Placement manage (Admin always allowed) |
| POST | `/placements/{id}/mark-placed` | `markPlaced` | Placement manage (Admin always allowed) |
| GET | `/placements/{id}/stage-history` | `getStageHistory` | Read or Manage (Admin always allowed) |
| POST | `/placements/{id}/invoice` | `generateInvoice` | Billing manage (Admin always allowed) |
| GET | `/clients/{clientId}/invoices` | `getInvoices` | Read or Manage (Admin always allowed) |
| POST | `/invoices/{id}/send` | `sendInvoice` | Billing manage (Admin always allowed) |
| POST | `/invoices/{id}/payments` | `recordPayment` | Billing manage (Admin always allowed) |
| POST | `/placements/{id}/fail-guarantee` | `failGuarantee` | Placement manage (Admin always allowed) |
| POST | `/placements/{id}/replacement-search` | `openReplacementSearch` | Placement manage (Admin always allowed) |
| PUT | `/requisitions/{id}` | `updateRequisition` | Manage (Admin always allowed) |
| POST | `/requisitions/{id}/reopen` | `reopenRequisition` | Manage (Admin always allowed) |

## CreditNoteController

Credit notes

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/invoices/{invoiceId}/credit-notes` | `list` | Read or Manage (Admin always allowed) |
| POST | `/invoices/{invoiceId}/credit-notes` | `issue` | Billing manage (Admin always allowed) |

## CvReadController

Read a CV and suggest details

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{id}/cv-suggestions` | `suggestions` | CV (Admin always allowed) |

## FeedbackController

Client feedback on a candidate (agency side)

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{candidateId}/client-feedback` | `list` | Candidate read (Admin always allowed) |
| POST | `/candidates/{candidateId}/client-feedback` | `record` | Placement manage (Admin always allowed) |

## InterviewController

Interviews, results, invites, texts, message log

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/requisitions/{requisitionId}/interviews` | `forRole` | Read or Manage (Admin always allowed) |
| POST | `/requisitions/{requisitionId}/interviews` | `book` | Placement manage (Admin always allowed) |
| GET | `/interviews/upcoming` | `upcoming` | Read or Manage (Admin always allowed) |
| PUT | `/interviews/{id}` | `reschedule` | Placement manage (Admin always allowed) |
| POST | `/interviews/{id}/done` | `done` | Placement manage (Admin always allowed) |
| PUT | `/interviews/{id}/result` | `result` | Placement manage (Admin always allowed) |
| POST | `/interviews/{id}/cancel` | `cancel` | Placement manage (Admin always allowed) |
| POST | `/interviews/{id}/no-show` | `noShow` | Placement manage (Admin always allowed) |
| POST | `/interviews/{id}/sms` | `sms` | Placement manage (Admin always allowed) |
| POST | `/interviews/{id}/invite` | `invite` | Placement manage (Admin always allowed) |
| GET | `/candidates/{candidateId}/interviews` | `forCandidate` | Candidate read (Admin always allowed) |
| GET | `/candidates/{candidateId}/messages` | `messages` | Candidate read (Admin always allowed) |
| POST | `/candidates/{candidateId}/messages` | `logMessage` | Placement manage (Admin always allowed) |

## InterviewReplyController

Public interview reply page (no login)

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/public/interview-reply/{token}` | `view` | **Public** (no sign-in) |
| POST | `/public/interview-reply/{token}` | `answer` | **Public** (no sign-in) |

## MatchingController

Best matches for a role

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/requisitions/{requisitionId}/matches` | `matches` | Candidate read (Admin always allowed) |

## PortalAuthController

Client portal sign-up and sign-in

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| POST | `/portal/auth/register` | `register` | **Public** (no sign-in) |
| POST | `/portal/auth/login` | `login` | **Public** (no sign-in) |

## PortalDataController

Client portal data: roles, candidates, timesheets, invoices, feedback

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/portal/clients` | `getMyClients` | Portal user (signed-in portal login) |
| GET | `/portal/clients/{clientId}/requisitions` | `getMyRequisitions` | Portal user (signed-in portal login) |
| GET | `/portal/clients/{clientId}/requisitions/{requisitionId}/placements` | `getMyPlacements` | Portal user (signed-in portal login) |
| GET | `/portal/clients/{clientId}/invoices` | `getMyInvoices` | Portal user (signed-in portal login) |
| GET | `/portal/clients/{clientId}/timesheets` | `getMyTimesheets` | Portal user (signed-in portal login) |
| POST | `/portal/clients/{clientId}/timesheets/{timesheetId}/confirm` | `confirmTimesheet` | Portal user (signed-in portal login) |
| POST | `/portal/clients/{clientId}/timesheets/{timesheetId}/dispute` | `disputeTimesheet` | Portal user (signed-in portal login) |
| GET | `/portal/clients/{clientId}/feedback` | `getMyFeedback` | Portal user (signed-in portal login) |
| POST | `/portal/clients/{clientId}/placements/{placementId}/feedback` | `giveFeedback` | Portal user (signed-in portal login) |

## RefundController

Refunds and replacement search

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/invoices/{invoiceId}/refunds` | `list` | Read or Manage (Admin always allowed) |
| POST | `/invoices/{invoiceId}/refunds` | `record` | Billing manage (Admin always allowed) |

## ReportController

Dashboard, pipeline, roles, invoices, reports

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/dashboard` | `dashboard` | Read or Manage (Admin always allowed) |
| GET | `/pipeline` | `pipeline` | Read or Manage (Admin always allowed) |
| GET | `/roles` | `roles` | Read or Manage (Admin always allowed) |
| GET | `/invoices` | `invoices` | Read or Manage (Admin always allowed) |
| GET | `/reports` | `catalogue` | Read or Manage (Admin always allowed) |
| GET | `/reports/{type}` | `report` | Read or Manage (Admin always allowed) |
| GET | `/reports/{type}/csv` | `reportCsv` | Read or Manage (Admin always allowed) |

## RequisitionBriefController

Role brief and advert check

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| POST | `/requisitions/brief` | `create` | Manage (Admin always allowed) |
| GET | `/requisitions/{id}/brief` | `get` | Read or Manage (Admin always allowed) |
| PUT | `/requisitions/{id}/brief` | `update` | Manage (Admin always allowed) |
| POST | `/requisitions/advert-check` | `check` | Manage (Admin always allowed) |

## SavedSearchController

Saved candidate searches

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/saved-searches` | `list` | Candidate read (Admin always allowed) |
| PUT | `/saved-searches` | `save` | Placement manage (Admin always allowed) |
| DELETE | `/saved-searches/{id}` | `delete` | Placement manage (Admin always allowed) |

## TempController

Temp staffing: assignments, timesheets, invoicing, payroll export

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/temp/assignments` | `list` | Read or Manage (Admin always allowed) |
| POST | `/temp/assignments` | `create` | Placement manage (Admin always allowed) |
| PUT | `/temp/assignments/{id}` | `update` | Placement manage (Admin always allowed) |
| POST | `/temp/assignments/{id}/end` | `end` | Placement manage (Admin always allowed) |
| GET | `/temp/assignments/{id}/timesheets` | `timesheets` | Read or Manage (Admin always allowed) |
| PUT | `/temp/assignments/{id}/timesheets/{weekStart}` | `saveHours` | Placement manage (Admin always allowed) |
| POST | `/temp/assignments/{id}/timesheets/{weekStart}/submit` | `submit` | Placement manage (Admin always allowed) |
| POST | `/temp/assignments/{id}/timesheets/{weekStart}/approve` | `approve` | Billing manage (Admin always allowed) |
| POST | `/temp/assignments/{id}/timesheets/{weekStart}/reject` | `reject` | Billing manage (Admin always allowed) |
| POST | `/temp/clients/{clientId}/invoice` | `invoice` | Billing manage (Admin always allowed) |
| GET | `/temp/timesheets/pending` | `pending` | Read or Manage (Admin always allowed) |
| GET | `/temp/billable` | `billable` | Read or Manage (Admin always allowed) |
| GET | `/temp/invoices` | `tempInvoices` | Read or Manage (Admin always allowed) |
| GET | `/temp/invoices/{invoiceId}/schedule` | `schedule` | Read or Manage (Admin always allowed) |
| GET | `/temp/payroll-export` | `payrollExport` | Billing manage (Admin always allowed) |

## TimelineController

Candidate history timeline

| Method | Path | Handler | Who may call it |
|---|---|---|---|
| GET | `/candidates/{candidateId}/timeline` | `timeline` | Candidate read (Admin always allowed) |
