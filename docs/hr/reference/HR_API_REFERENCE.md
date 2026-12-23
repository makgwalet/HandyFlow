# HR module: API reference

*Generated from the controllers in `platform/.../hr/api` and the employee portal controller. Regenerate when endpoints change (see `docs/hr/reference/README.md`). The right shown is the `@PreAuthorize` on the endpoint, or on its class when the method has none. "signed in" means any signed-in person may call it and the service decides what that person may see (see the access model, `HR_04_ACCESS_MODEL`).*

**365 endpoints in 39 controllers.**

Payroll rights `PayrollAccess.*` mean: canRead = PAYROLL_READ/PREPARE/APPROVE/FINALISE; canPrepare = PAYROLL_PREPARE; canApprove = PAYROLL_APPROVE; canFinalise = PAYROLL_FINALISE; canExport = PAYROLL_STATUTORY_EXPORT; canConfigure = PAYROLL_CONFIGURATION_ADMIN; canReview = read, approve or finalise. Until 31 Dec 2026 the legacy PAYROLL_RUN and USER_UPDATE are still accepted for read and prepare, and PAYROLL_READ or PAYROLL_RUN for export.

## AttendanceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/attendance/me` | signed in | `me` |
| POST | `/api/v1/hr/attendance/clock-in` | signed in | `clockIn` |
| POST | `/api/v1/hr/attendance/clock-out` | signed in | `clockOut` |
| GET | `/api/v1/hr/attendance/timesheet` | signed in | `timesheet` |
| GET | `/api/v1/hr/attendance/register` | signed in | `register` |
| POST | `/api/v1/hr/attendance/entries` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE','HR_TEAM_READ') | `add` |
| PUT | `/api/v1/hr/attendance/entries/{id}` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE','HR_TEAM_READ') | `correct` |
| POST | `/api/v1/hr/attendance/entries/{id}/void` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE','HR_TEAM_READ') | `voidEntry` |
| GET | `/api/v1/hr/attendance/schedules` | signed in | `schedules` |
| POST | `/api/v1/hr/attendance/schedules` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE') | `addSchedule` |
| PUT | `/api/v1/hr/attendance/schedules/{id}` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE') | `saveSchedule` |
| PUT | `/api/v1/hr/attendance/schedules/{id}/default` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE') | `makeDefault` |
| PUT | `/api/v1/hr/attendance/schedules/{id}/active` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE') | `setActive` |
| PUT | `/api/v1/hr/attendance/employees/{employeeId}/schedule` | hasAnyAuthority('HR_MANAGE','HR_ATTENDANCE_MANAGE') | `assign` |

## BenefitController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employees/{id}/benefits` | PayrollAccess.canReview | `list` |
| POST | `/api/v1/hr/employees/{id}/benefits` | PayrollAccess.canPrepare | `add` |
| POST | `/api/v1/hr/benefits/{id}/end` | PayrollAccess.canPrepare | `end` |

## CoidaEarningsController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/coida/earnings` | PayrollAccess.canExport | `earnings` |
| GET | `/api/v1/hr/coida/earnings.csv` | PayrollAccess.canExport | `csv` |

## CostingController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/costing` | PayrollAccess.canRead | `view` |
| POST | `/api/v1/hr/costing/cost-centres` | PayrollAccess.canConfigure | `addCostCentre` |
| PUT | `/api/v1/hr/costing/cost-centres/{id}/active` | PayrollAccess.canConfigure | `costCentreActive` |
| POST | `/api/v1/hr/costing/pay-groups` | PayrollAccess.canConfigure | `addPayGroup` |
| PUT | `/api/v1/hr/costing/pay-groups/{id}/active` | PayrollAccess.canConfigure | `payGroupActive` |
| PUT | `/api/v1/hr/costing/employees/{employeeId}` | PayrollAccess.canConfigure | `assign` |
| GET | `/api/v1/hr/costing/pay-runs/{payRunId}/report` | PayrollAccess.canRead | `report` |

## DataProtectionAdminController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/hr/data-protection` | hasRole('SUPERADMIN') | `status` |
| POST | `/api/v1/admin/hr/data-protection/encrypt-existing` | hasRole('SUPERADMIN') | `encryptExisting` |

## DeductionController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/deductions` | PayrollAccess.canReview | `list` |
| GET | `/api/v1/hr/deductions/{id}` | PayrollAccess.canReview | `detail` |
| POST | `/api/v1/hr/employees/{employeeId}/deductions` | PayrollAccess.canPrepare | `add` |
| POST | `/api/v1/hr/deductions/{id}/pause` | PayrollAccess.canPrepare | `pause` |
| POST | `/api/v1/hr/deductions/{id}/resume` | PayrollAccess.canPrepare | `resume` |
| POST | `/api/v1/hr/deductions/{id}/cancel` | PayrollAccess.canPrepare | `cancel` |
| POST | `/api/v1/hr/deductions/{id}/instalment` | PayrollAccess.canPrepare | `instalment` |
| GET | `/api/v1/hr/deductions/{id}/files` | PayrollAccess.canReview | `files` |
| POST | `/api/v1/hr/deductions/{id}/files` | PayrollAccess.canPrepare | `addFile` |
| GET | `/api/v1/hr/deductions/{id}/files/{evidenceId}/download` | PayrollAccess.canReview | `download` |
| POST | `/api/v1/hr/deductions/{id}/files/{evidenceId}/remove` | PayrollAccess.canPrepare | `removeFile` |

## Emp201Controller

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| POST | `/api/v1/hr/emp201/{id}/submit` | PayrollAccess.canFinalise | `submit` |
| POST | `/api/v1/hr/emp201/{id}/pay` | PayrollAccess.canFinalise | `pay` |

## EmployeeDraftController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employee-drafts` | hasAuthority('HR_MANAGE') | `mine` |
| GET | `/api/v1/hr/employee-drafts/{id}` | hasAuthority('HR_MANAGE') | `one` |
| POST | `/api/v1/hr/employee-drafts` | hasAuthority('HR_MANAGE') | `create` |
| PUT | `/api/v1/hr/employee-drafts/{id}` | hasAuthority('HR_MANAGE') | `replace` |
| DELETE | `/api/v1/hr/employee-drafts/{id}` | hasAuthority('HR_MANAGE') | `delete` |

## EquityProfileController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/equity/profile` | hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') | `profile` |
| GET | `/api/v1/hr/equity/movement` | hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') | `movement` |
| GET | `/api/v1/hr/equity/pay` | hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') and PayrollAccess.canRead | `pay` |
| GET | `/api/v1/hr/equity/people` | hasAuthority('HR_MANAGE') | `people` |
| PUT | `/api/v1/hr/equity/people/{employeeId}/level` | hasAuthority('HR_MANAGE') | `setLevel` |

## ErController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employee-relations/cases` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `list` |
| GET | `/api/v1/hr/employee-relations/cases/{id}` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `get` |
| POST | `/api/v1/hr/employee-relations/cases` | hasAnyAuthority('HR_ER_MANAGE') | `open` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/investigate` | hasAnyAuthority('HR_ER_MANAGE') | `investigate` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/assign` | hasAnyAuthority('HR_ER_MANAGE') | `assign` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/parties` | hasAnyAuthority('HR_ER_MANAGE') | `parties` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/confidential` | hasAnyAuthority('HR_ER_MANAGE') | `confidential` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/notice` | hasAnyAuthority('HR_ER_MANAGE') | `notice` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/hearing` | hasAnyAuthority('HR_ER_MANAGE') | `hearing` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/informal` | hasAnyAuthority('HR_ER_DECIDE') | `informal` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/decision` | hasAnyAuthority('HR_ER_DECIDE') | `decision` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/grievance-decision` | hasAnyAuthority('HR_ER_DECIDE') | `grievanceDecision` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/incapacity-decision` | hasAnyAuthority('HR_ER_DECIDE') | `incapacityDecision` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/communicate` | hasAnyAuthority('HR_ER_MANAGE') | `communicate` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/appeal` | hasAnyAuthority('HR_ER_MANAGE') | `appeal` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/appeal-decision` | hasAnyAuthority('HR_ER_DECIDE') | `appealDecision` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/grievance-escalation-decision` | hasAnyAuthority('HR_ER_DECIDE') | `escalationDecision` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/close` | hasAnyAuthority('HR_ER_MANAGE') | `close` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/withdraw` | hasAnyAuthority('HR_ER_MANAGE') | `withdraw` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/suspend` | hasAnyAuthority('HR_ER_MANAGE') | `suspend` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/suspension/end` | hasAnyAuthority('HR_ER_MANAGE') | `endSuspension` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/end-employment` | hasAnyAuthority('HR_ER_DECIDE') | `endEmployment` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/warning-validity` | hasAnyAuthority('HR_ER_DECIDE') | `warningValidity` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/steps` | hasAnyAuthority('HR_ER_MANAGE') | `step` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/review` | hasAnyAuthority('HR_ER_MANAGE') | `review` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/return-to-investigation` | hasAnyAuthority('HR_ER_MANAGE') | `returnToInvestigation` |
| GET | `/api/v1/hr/employee-relations/employees/{employeeId}/warnings` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `warnings` |
| GET | `/api/v1/hr/employee-relations/policy` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `getPolicy` |
| PUT | `/api/v1/hr/employee-relations/policy` | hasAnyAuthority('HR_ER_DECIDE') | `savePolicy` |
| GET | `/api/v1/hr/employee-relations/mine` | signed in | `mine` |
| GET | `/api/v1/hr/employee-relations/mine/{id}` | signed in | `mineOne` |
| POST | `/api/v1/hr/employee-relations/mine/grievances` | signed in | `lodge` |
| POST | `/api/v1/hr/employee-relations/mine/{id}/acknowledge` | signed in | `acknowledge` |
| POST | `/api/v1/hr/employee-relations/mine/{id}/appeal` | signed in | `appealOwn` |
| GET | `/api/v1/hr/employee-relations/cases/{id}/evidence` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `evidence` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/evidence` | hasAnyAuthority('HR_ER_MANAGE') | `addEvidence` |
| GET | `/api/v1/hr/employee-relations/cases/{id}/evidence/{evidenceId}/download` | hasAnyAuthority('HR_ER_READ','HR_ER_MANAGE','HR_ER_DECIDE') | `downloadEvidence` |
| POST | `/api/v1/hr/employee-relations/cases/{id}/evidence/{evidenceId}/remove` | hasAnyAuthority('HR_ER_MANAGE') | `removeEvidence` |

## HrController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employees` | hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ','PAYROLL_RUN','PAYROLL_PREPARE','PAYROLL_APPROVE') or line manager (has reports) | `getEmployees` |
| GET | `/api/v1/hr/employees/{id}` | hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ') or line manager (has reports) | `getEmployee` |
| POST | `/api/v1/hr/employees` | hasAnyAuthority('HR_MANAGE') | `createEmployee` |
| PUT | `/api/v1/hr/employees/{id}` | hasAnyAuthority('HR_MANAGE') | `updateEmployee` |
| POST | `/api/v1/hr/employees/{id}/terminate` | hasAnyAuthority('HR_MANAGE') | `terminateEmployee` |
| GET | `/api/v1/hr/terminations/pending` | hasAuthority('HR_MANAGE') | `pendingTerminations` |
| POST | `/api/v1/hr/terminations/{requestId}/approve` | hasAuthority('HR_MANAGE') | `approveTermination` |
| POST | `/api/v1/hr/terminations/{requestId}/reject` | hasAuthority('HR_MANAGE') | `rejectTermination` |
| POST | `/api/v1/hr/terminations/{requestId}/cancel` | hasAnyAuthority('HR_MANAGE') | `cancelTermination` |
| POST | `/api/v1/hr/employees/{id}/status-change` | hasAuthority('HR_MANAGE') | `changeStatus` |
| GET | `/api/v1/hr/status-changes/waiting` | hasAuthority('HR_MANAGE') | `statusChangesWaiting` |
| POST | `/api/v1/hr/status-changes/{requestId}/approve` | hasAuthority('HR_MANAGE') | `approveStatusChange` |
| POST | `/api/v1/hr/status-changes/{requestId}/reject` | hasAuthority('HR_MANAGE') | `rejectStatusChange` |
| POST | `/api/v1/hr/status-changes/{requestId}/cancel` | hasAuthority('HR_MANAGE') | `cancelStatusChange` |
| POST | `/api/v1/hr/status-changes/{requestId}/review` | hasAuthority('HR_MANAGE') | `reviewEmergencySuspension` |
| PUT | `/api/v1/hr/employees/{id}/manager` | hasAnyAuthority('HR_MANAGE') | `setManager` |
| PUT | `/api/v1/hr/employees/{id}/user-link` | hasAnyAuthority('HR_MANAGE') | `linkUser` |
| GET | `/api/v1/hr/employees/{id}/audit` | hasAnyAuthority('HR_MANAGE','HR_SENSITIVE_READ','HR_COMPENSATION_APPROVE') | `employeeAudit` |
| POST | `/api/v1/hr/employees/{id}/changes/compensation` | hasAuthority('HR_COMPENSATION_MANAGE') | `requestCompensation` |
| POST | `/api/v1/hr/employees/{id}/changes/bank` | hasAuthority('HR_COMPENSATION_MANAGE') | `requestBank` |
| GET | `/api/v1/hr/employees/{id}/changes` | hasAnyAuthority('HR_COMPENSATION_READ','HR_COMPENSATION_MANAGE','HR_COMPENSATION_APPROVE') | `employeeChanges` |
| GET | `/api/v1/hr/employee-changes/pending` | hasAnyAuthority('HR_COMPENSATION_READ','HR_COMPENSATION_MANAGE','HR_COMPENSATION_APPROVE') | `pendingChanges` |
| POST | `/api/v1/hr/employee-changes/{changeId}/approve` | hasAuthority('HR_COMPENSATION_APPROVE') | `approveChange` |
| POST | `/api/v1/hr/employee-changes/{changeId}/reject` | hasAuthority('HR_COMPENSATION_APPROVE') | `rejectChange` |
| POST | `/api/v1/hr/employee-changes/{changeId}/cancel` | hasAuthority('HR_COMPENSATION_MANAGE') | `cancelChange` |
| GET | `/api/v1/hr/employees/access-review` | hasAnyAuthority('HR_MANAGE') | `employeeAccessReview` |
| GET | `/api/v1/hr/employees/{id}/leave-balances` | hasAnyAuthority('HR_READ','HR_MANAGE') | `getLeaveBalances` |
| GET | `/api/v1/hr/leave-policy` | hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE','LEAVE_ADJUST') | `leavePolicy` |
| PUT | `/api/v1/hr/leave-policy` | hasAuthority('HR_MANAGE') | `updateLeavePolicy` |
| GET | `/api/v1/hr/leave-policy/at-risk` | hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_ADJUST') | `leaveAtRisk` |
| GET | `/api/v1/hr/employees/{id}/leave-statement` | hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE','LEAVE_ADJUST') | `leaveStatement` |
| GET | `/api/v1/hr/leave-requests` | hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE') or line manager (has reports) | `getLeaveRequests` |
| POST | `/api/v1/hr/employees/{id}/leave-requests` | hasAnyAuthority('HR_MANAGE','LEAVE_APPROVE') | `submitLeaveRequest` |
| POST | `/api/v1/hr/leave-requests/{id}/approve` | hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE') or line manager (has reports) | `approveLeave` |
| POST | `/api/v1/hr/leave-requests/{id}/reject` | hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE') or line manager (has reports) | `rejectLeave` |
| POST | `/api/v1/hr/leave-requests/{id}/cancel` | hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE','LEAVE_ADJUST') or line manager (has reports) | `cancelLeave` |
| POST | `/api/v1/hr/employees/{id}/leave-adjustments` | hasAuthority('LEAVE_ADJUST') | `adjustLeave` |
| GET | `/api/v1/hr/employees/{id}/disciplinary` | hasAnyAuthority('HR_READ','HR_MANAGE') | `getDisciplinary` |
| POST | `/api/v1/hr/employees/{id}/disciplinary` | hasAnyAuthority('HR_MANAGE') | `addDisciplinary` |
| GET | `/api/v1/hr/pay-runs` | PayrollAccess.canRead | `getPayRuns` |
| POST | `/api/v1/hr/pay-runs` | PayrollAccess.canPrepare | `createPayRun` |
| POST | `/api/v1/hr/pay-runs/{id}/process` | PayrollAccess.canPrepare | `processPayRun` |
| GET | `/api/v1/hr/pay-runs/{id}/review` | PayrollAccess.canReview | `reviewPayRun` |
| GET | `/api/v1/hr/pay-runs/{id}/warnings` | PayrollAccess.canReview | `payRunWarnings` |
| GET | `/api/v1/hr/pay-runs/{id}/warnings/by-person` | PayrollAccess.canReview | `payRunPointsByPerson` |
| POST | `/api/v1/hr/pay-runs/{id}/approve` | PayrollAccess.canApprove | `approvePayRun` |
| POST | `/api/v1/hr/pay-runs/{id}/send-back` | PayrollAccess.canApprove | `sendBackPayRun` |
| POST | `/api/v1/hr/pay-runs/{id}/cancel` | PayrollAccess.canPrepare | `cancelPayRun` |
| POST | `/api/v1/hr/pay-runs/{id}/finalise` | PayrollAccess.canFinalise | `finalisePayRun` |
| GET | `/api/v1/hr/pay-runs/{id}/history` | PayrollAccess.canReview | `payRunHistory` |
| GET | `/api/v1/hr/payroll/settings` | PayrollAccess.canReview | `payrollSettings` |
| PUT | `/api/v1/hr/payroll/settings` | PayrollAccess.canConfigure | `updatePayrollSettings` |
| GET | `/api/v1/hr/payroll/access-ending` | PayrollAccess.canConfigure | `payrollAccessEnding` |
| GET | `/api/v1/hr/payroll/access-review` | PayrollAccess.canConfigure | `payrollAccessReview` |
| GET | `/api/v1/hr/pay-runs/{id}/payslips` | PayrollAccess.canRead | `getPayRunPayslips` |
| GET | `/api/v1/hr/employees/{id}/payslips` | signed in | `getEmployeePayslips` |
| GET | `/api/v1/hr/emp201` | PayrollAccess.canRead | `getEmp201s` |
| GET | `/api/v1/hr/payslips/{id}/pdf` | signed in | `downloadPayslip` |
| POST | `/api/v1/hr/employees/{id}/portal-invite` | hasAnyAuthority('HR_MANAGE') | `invitePortalAccess` |
| GET | `/api/v1/hr/emp201/{id}/pdf` | PayrollAccess.canExport | `downloadEmp201` |
| GET | `/api/v1/hr/access-review/user-rights` | hasAnyAuthority('HR_MANAGE','ROLE_MANAGE') | `userRightsReview` |
| GET | `/api/v1/hr/org-chart` | hasAnyAuthority('HR_READ','HR_MANAGE') | `getOrgChart` |
| GET | `/api/v1/hr/statutory/outlook` | PayrollAccess.canConfigure | `taxYearOutlook` |
| GET | `/api/v1/hr/statutory/tax-years` | PayrollAccess.canRead | `getTaxYears` |
| GET | `/api/v1/hr/payroll/impact-report` | PayrollAccess.canRead | `getImpactReport` |
| GET | `/api/v1/hr/employees/{id}/medical-scheme` | hasAuthority('HR_MANAGE') or PayrollAccess.canRead | `getMedicalScheme` |
| POST | `/api/v1/hr/employees/{id}/medical-scheme` | hasAuthority('HR_MANAGE') or PayrollAccess.canPrepare | `addMedicalScheme` |

## HrRoleTemplateController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/role-templates` | hasAnyAuthority('HR_MANAGE','ROLE_MANAGE') | `list` |
| POST | `/api/v1/hr/role-templates/{key}/add` | hasAuthority('ROLE_MANAGE') | `add` |

## HrSelfServiceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/me` | signed in | `me` |
| GET | `/api/v1/hr/me/payslips` | signed in | `payslips` |
| GET | `/api/v1/hr/me/payslips/{id}/notes` | signed in | `payslipNotes` |
| GET | `/api/v1/hr/me/payslips/{id}/pdf` | signed in | `payslipPdf` |
| GET | `/api/v1/hr/me/leave-balances` | signed in | `balances` |
| GET | `/api/v1/hr/me/leave-requests` | signed in | `requests` |
| POST | `/api/v1/hr/me/leave-requests` | signed in | `submit` |
| POST | `/api/v1/hr/me/leave-requests/{id}/cancel` | signed in | `cancel` |

## LeaveEntitlementController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/leave-entitlements` | hasAnyAuthority('HR_MANAGE','HR_READ') | `view` |
| PUT | `/api/v1/hr/leave-entitlements/company` | hasAuthority('HR_MANAGE') | `setCompany` |
| PUT | `/api/v1/hr/leave-entitlements/employees/{employeeId}` | hasAuthority('HR_MANAGE') | `setEmployee` |

## LeavePayRuleController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/leave-pay-rules` | hasAnyAuthority('HR_MANAGE','HR_READ') or PayrollAccess.canRead | `list` |
| PUT | `/api/v1/hr/leave-pay-rules/{leaveType}` | PayrollAccess.canConfigure | `set` |

## LetterController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/letters/templates` | hasAnyAuthority('HR_LETTER_READ','HR_LETTER_MANAGE','HR_LETTER_ISSUE') | `templates` |
| POST | `/api/v1/hr/letters/templates` | hasAnyAuthority('HR_LETTER_MANAGE') | `createTemplate` |
| PUT | `/api/v1/hr/letters/templates/{id}` | hasAnyAuthority('HR_LETTER_MANAGE') | `saveTemplate` |
| POST | `/api/v1/hr/letters/templates/{id}/restore` | hasAnyAuthority('HR_LETTER_MANAGE') | `restoreTemplate` |
| GET | `/api/v1/hr/letters` | hasAnyAuthority('HR_LETTER_READ','HR_LETTER_MANAGE','HR_LETTER_ISSUE') | `list` |
| GET | `/api/v1/hr/letters/{id}` | hasAnyAuthority('HR_LETTER_READ','HR_LETTER_MANAGE','HR_LETTER_ISSUE') | `get` |
| POST | `/api/v1/hr/letters/prepare` | hasAnyAuthority('HR_LETTER_ISSUE') | `prepare` |
| POST | `/api/v1/hr/letters/bulk/prepare` | hasAnyAuthority('HR_LETTER_ISSUE') | `prepareBulk` |
| POST | `/api/v1/hr/letters/bulk/issue` | hasAnyAuthority('HR_LETTER_ISSUE') | `issueBulk` |
| PUT | `/api/v1/hr/letters/{id}/draft` | hasAnyAuthority('HR_LETTER_ISSUE') | `updateDraft` |
| POST | `/api/v1/hr/letters/{id}/issue` | hasAnyAuthority('HR_LETTER_ISSUE') | `issue` |
| POST | `/api/v1/hr/letters/{id}/void` | hasAnyAuthority('HR_LETTER_ISSUE') | `voidLetter` |
| GET | `/api/v1/hr/letters/{id}/pdf` | hasAnyAuthority('HR_LETTER_READ','HR_LETTER_MANAGE','HR_LETTER_ISSUE') | `pdf` |
| GET | `/api/v1/hr/letters/mine` | signed in | `mine` |
| GET | `/api/v1/hr/letters/mine/{id}` | signed in | `mineOne` |
| GET | `/api/v1/hr/letters/mine/{id}/pdf` | signed in | `minePdf` |
| POST | `/api/v1/hr/letters/mine/{id}/acknowledge` | signed in | `acknowledge` |

## OnboardingController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/onboardings` | hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ','HR_ONBOARDING_MANAGE') | `list` |
| GET | `/api/v1/hr/onboardings/{id}` | hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ','HR_ONBOARDING_MANAGE') | `get` |
| POST | `/api/v1/hr/employees/{employeeId}/onboarding` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `start` |
| POST | `/api/v1/hr/onboardings/{id}/tasks` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `addTask` |
| POST | `/api/v1/hr/onboarding-tasks/{taskId}/complete` | signed in | `complete` |
| POST | `/api/v1/hr/onboarding-tasks/{taskId}/waive` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `waive` |
| POST | `/api/v1/hr/onboarding-tasks/{taskId}/reopen` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `reopen` |
| PUT | `/api/v1/hr/onboarding-tasks/{taskId}/assignee` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `assign` |
| PUT | `/api/v1/hr/onboarding-tasks/{taskId}/due` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `due` |
| PUT | `/api/v1/hr/onboardings/{id}/probation` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `probation` |
| POST | `/api/v1/hr/onboardings/{id}/finish` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `finish` |
| POST | `/api/v1/hr/onboardings/{id}/cancel` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `cancel` |
| GET | `/api/v1/hr/onboarding-templates` | hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ','HR_ONBOARDING_MANAGE') | `templates` |
| POST | `/api/v1/hr/onboarding-templates` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `addTemplate` |
| PUT | `/api/v1/hr/onboarding-templates/{id}` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `saveTemplate` |
| PUT | `/api/v1/hr/onboarding-templates/{id}/active` | hasAnyAuthority('HR_MANAGE','HR_ONBOARDING_MANAGE') | `setActive` |

## OvertimeController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| POST | `/api/v1/hr/overtime/request` | signed in | `request` |
| GET | `/api/v1/hr/overtime` | signed in | `list` |
| GET | `/api/v1/hr/overtime/mine` | signed in | `mine` |
| POST | `/api/v1/hr/overtime/{id}/approve` | hasAnyAuthority('HR_MANAGE','HR_OVERTIME_APPROVE') | `approve` |
| POST | `/api/v1/hr/overtime/{id}/reject` | hasAnyAuthority('HR_MANAGE','HR_OVERTIME_APPROVE') | `reject` |
| POST | `/api/v1/hr/overtime/{id}/withdraw` | signed in | `withdraw` |

## ParentalClaimFactsController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/parental-claim-facts/{employeeId}/file.csv` | hasAuthority('HR_SENSITIVE_READ') and hasAuthority('HR_MANAGE') and PayrollAccess.canRead | `file` |

## ParentalPoolController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/parental-pools` | hasAnyAuthority('HR_MANAGE','HR_READ') | `view` |
| GET | `/api/v1/hr/parental-pools/{id}/history` | hasAnyAuthority('HR_MANAGE','HR_READ') | `history` |
| POST | `/api/v1/hr/parental-pools` | hasAuthority('HR_MANAGE') | `create` |
| PUT | `/api/v1/hr/parental-pools/{id}/total` | hasAuthority('HR_MANAGE') | `total` |
| PUT | `/api/v1/hr/parental-pools/{id}/shares` | hasAuthority('HR_MANAGE') | `allocate` |
| POST | `/api/v1/hr/parental-pools/{id}/shares/{employeeId}/put-on-balance` | hasAuthority('HR_MANAGE') and hasAuthority('LEAVE_ADJUST') | `apply` |
| POST | `/api/v1/hr/parental-pools/{id}/close` | hasAuthority('HR_MANAGE') | `close` |

## PayAdjustmentController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employees/{id}/eti` | PayrollAccess.canReview | `etiFor` |
| PUT | `/api/v1/hr/employees/{id}/eti` | PayrollAccess.canPrepare | `etiUpdate` |
| GET | `/api/v1/hr/pay-adjustments` | PayrollAccess.canReview | `list` |
| GET | `/api/v1/hr/employees/{id}/pay-adjustments` | PayrollAccess.canReview | `forEmployee` |
| POST | `/api/v1/hr/employees/{id}/pay-adjustments` | PayrollAccess.canPrepare | `add` |
| GET | `/api/v1/hr/employees/{id}/leave-advance` | PayrollAccess.canReview | `leaveAdvance` |
| POST | `/api/v1/hr/employees/{id}/leave-advance/recover` | PayrollAccess.canPrepare | `recoverLeaveAdvance` |
| GET | `/api/v1/hr/employees/{id}/notice-pay` | PayrollAccess.canReview | `noticePay` |
| POST | `/api/v1/hr/employees/{id}/notice-pay/enter` | PayrollAccess.canPrepare | `enterNoticePay` |
| GET | `/api/v1/hr/employees/{id}/severance` | PayrollAccess.canReview | `severance` |
| POST | `/api/v1/hr/employees/{id}/severance/enter` | PayrollAccess.canPrepare | `enterSeverance` |
| GET | `/api/v1/hr/payslips/{id}/corrections` | PayrollAccess.canReview | `corrections` |
| POST | `/api/v1/hr/payslips/{id}/corrections` | PayrollAccess.canPrepare | `correct` |
| POST | `/api/v1/hr/pay-adjustments/{id}/cancel` | PayrollAccess.canPrepare | `cancel` |

## PayRunPaymentController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/pay-runs/{id}/payments` | PayrollAccess.canReview | `summary` |
| POST | `/api/v1/hr/pay-runs/{id}/payments/make-up` | PayrollAccess.canFinalise | `makeUp` |
| GET | `/api/v1/hr/pay-runs/{id}/payments/file` | PayrollAccess.canFinalise | `file` |
| POST | `/api/v1/hr/pay-runs/{id}/payments/confirm-paid` | PayrollAccess.canFinalise | `confirmPaid` |
| POST | `/api/v1/hr/pay-runs/{id}/payments/returns/preview` | PayrollAccess.canFinalise | `previewReturns` |
| POST | `/api/v1/hr/pay-runs/{id}/payments/returns/apply` | PayrollAccess.canFinalise | `applyReturns` |
| POST | `/api/v1/hr/pay-run-payments/{id}/return` | PayrollAccess.canFinalise | `markReturned` |

## PayRunTaxYearController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/pay-runs/tax-year-labels` | PayrollAccess.canReview | `preview` |
| POST | `/api/v1/hr/pay-runs/tax-year-labels/apply` | PayrollAccess.canConfigure | `apply` |

## PayrollJournalController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/accounting/settings` | PayrollAccess.canRead | `settings` |
| PUT | `/api/v1/hr/accounting/settings` | PayrollAccess.canConfigure | `save` |
| GET | `/api/v1/hr/accounting/cost-centres` | PayrollAccess.canRead | `centres` |
| PUT | `/api/v1/hr/accounting/cost-centres/{costCentreId}` | PayrollAccess.canConfigure | `saveCentre` |
| GET | `/api/v1/hr/accounting/pay-runs/{payRunId}` | PayrollAccess.canRead | `preview` |
| POST | `/api/v1/hr/accounting/pay-runs/{payRunId}/post` | PayrollAccess.canFinalise | `post` |

## PayslipDeliveryController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/payslip-delivery/settings` | PayrollAccess.canRead | `settings` |
| PUT | `/api/v1/hr/payslip-delivery/settings` | PayrollAccess.canConfigure | `save` |
| GET | `/api/v1/hr/pay-runs/{id}/payslip-delivery` | PayrollAccess.canExport | `status` |
| POST | `/api/v1/hr/pay-runs/{id}/payslip-delivery/send` | PayrollAccess.canExport | `send` |
| GET | `/api/v1/hr/pay-runs/{id}/payslip-pack` | PayrollAccess.canExport | `pack` |

## PayslipNoteController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/pay-runs/{id}/employee-notes` | PayrollAccess.canReview | `list` |
| POST | `/api/v1/hr/pay-runs/{id}/employee-notes` | PayrollAccess.canPrepare | `add` |
| POST | `/api/v1/hr/pay-run-notes/{noteId}/withdraw` | PayrollAccess.canPrepare | `withdraw` |

## PerformanceController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/performance/me` | signed in | `me` |
| GET | `/api/v1/hr/performance/cycles` | hasAnyAuthority('HR_PERF_READ','HR_PERF_MANAGE') | `cycles` |
| GET | `/api/v1/hr/performance/cycles/{id}` | hasAnyAuthority('HR_PERF_READ','HR_PERF_MANAGE') | `cycle` |
| POST | `/api/v1/hr/performance/cycles` | hasAuthority('HR_PERF_MANAGE') | `createCycle` |
| PUT | `/api/v1/hr/performance/cycles/{id}` | hasAuthority('HR_PERF_MANAGE') | `updateCycle` |
| DELETE | `/api/v1/hr/performance/cycles/{id}` | hasAuthority('HR_PERF_MANAGE') | `deleteCycle` |
| POST | `/api/v1/hr/performance/cycles/{id}/launch` | hasAuthority('HR_PERF_MANAGE') | `launch` |
| POST | `/api/v1/hr/performance/cycles/{id}/reviews` | hasAuthority('HR_PERF_MANAGE') | `addReview` |
| POST | `/api/v1/hr/performance/cycles/{id}/close` | hasAuthority('HR_PERF_MANAGE') | `closeCycle` |
| GET | `/api/v1/hr/performance/reviews` | signed in | `reviews` |
| GET | `/api/v1/hr/performance/reviews/{id}` | signed in | `review` |
| POST | `/api/v1/hr/performance/reviews/{id}/self` | signed in | `self` |
| POST | `/api/v1/hr/performance/reviews/{id}/manager` | signed in | `manager` |
| POST | `/api/v1/hr/performance/reviews/{id}/reviewer` | hasAuthority('HR_PERF_MANAGE') | `reviewer` |
| POST | `/api/v1/hr/performance/reviews/{id}/calibrate` | hasAuthority('HR_PERF_MANAGE') | `calibrate` |
| POST | `/api/v1/hr/performance/reviews/{id}/share` | hasAuthority('HR_PERF_MANAGE') | `share` |
| POST | `/api/v1/hr/performance/reviews/{id}/exclude` | hasAuthority('HR_PERF_MANAGE') | `exclude` |
| POST | `/api/v1/hr/performance/reviews/{id}/acknowledge` | signed in | `acknowledge` |
| POST | `/api/v1/hr/performance/reviews/{id}/feedback` | signed in | `askForFeedback` |
| GET | `/api/v1/hr/performance/feedback/mine` | signed in | `myFeedback` |
| POST | `/api/v1/hr/performance/feedback/{id}/submit` | signed in | `submitFeedback` |
| POST | `/api/v1/hr/performance/feedback/{id}/decline` | signed in | `declineFeedback` |
| GET | `/api/v1/hr/performance/goals` | signed in | `goals` |
| GET | `/api/v1/hr/performance/goals/{id}` | signed in | `goal` |
| POST | `/api/v1/hr/performance/goals` | signed in | `createGoal` |
| PUT | `/api/v1/hr/performance/goals/{id}` | signed in | `editGoal` |
| POST | `/api/v1/hr/performance/goals/{id}/approve` | signed in | `approveGoal` |
| POST | `/api/v1/hr/performance/goals/{id}/progress` | signed in | `goalProgress` |
| POST | `/api/v1/hr/performance/goals/{id}/close` | signed in | `closeGoal` |
| POST | `/api/v1/hr/performance/goals/{id}/cancel` | signed in | `cancelGoal` |
| GET | `/api/v1/hr/performance/plans` | signed in | `plans` |
| GET | `/api/v1/hr/performance/plans/{id}` | signed in | `plan` |
| POST | `/api/v1/hr/performance/plans` | hasAuthority('HR_PERF_MANAGE') | `createPlan` |
| PUT | `/api/v1/hr/performance/plans/{id}` | hasAuthority('HR_PERF_MANAGE') | `updatePlan` |
| POST | `/api/v1/hr/performance/plans/{id}/start` | hasAuthority('HR_PERF_MANAGE') | `startPlan` |
| POST | `/api/v1/hr/performance/plans/{id}/checkins` | signed in | `checkin` |
| POST | `/api/v1/hr/performance/plans/{id}/extend` | hasAuthority('HR_PERF_MANAGE') | `extend` |
| POST | `/api/v1/hr/performance/plans/{id}/close` | hasAuthority('HR_PERF_MANAGE') | `closePlan` |
| POST | `/api/v1/hr/performance/plans/{id}/cancel` | hasAuthority('HR_PERF_MANAGE') | `cancelPlan` |
| POST | `/api/v1/hr/performance/plans/{id}/acknowledge` | signed in | `acknowledgePlan` |
| POST | `/api/v1/hr/performance/plans/{id}/case` | hasAuthority('HR_PERF_MANAGE') | `linkCase` |

## ProfileController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/employees/{id}/relatives` | T(za.co.handyflow.platform.hr.application.internal.HrAccess).sensitive(HrAccess.held) | `list` |
| POST | `/api/v1/hr/employees/{id}/relatives` | hasAnyAuthority('HR_MANAGE') | `add` |
| PUT | `/api/v1/hr/employees/{id}/relatives/{relativeId}` | hasAnyAuthority('HR_MANAGE') | `update` |
| DELETE | `/api/v1/hr/employees/{id}/relatives/{relativeId}` | hasAnyAuthority('HR_MANAGE') | `remove` |
| GET | `/api/v1/hr/profile/relatives` | signed in | `mine` |
| POST | `/api/v1/hr/profile/relatives` | signed in | `addMine` |
| PUT | `/api/v1/hr/profile/relatives/{relativeId}` | signed in | `updateMine` |
| DELETE | `/api/v1/hr/profile/relatives/{relativeId}` | signed in | `removeMine` |
| GET | `/api/v1/hr/employees/{id}/career` | T(za.co.handyflow.platform.hr.application.internal.HrAccess).seesAll(HrAccess.held) | `careerOf` |
| POST | `/api/v1/hr/employees/{id}/career` | hasAnyAuthority('HR_MANAGE') | `addCareer` |
| DELETE | `/api/v1/hr/career/{eventId}` | hasAnyAuthority('HR_MANAGE') | `removeCareer` |
| GET | `/api/v1/hr/profile/career` | signed in | `careerMine` |

## RecurringEarningController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/recurring-earnings` | PayrollAccess.canReview | `list` |
| GET | `/api/v1/hr/recurring-earnings/{id}` | PayrollAccess.canReview | `detail` |
| POST | `/api/v1/hr/employees/{employeeId}/recurring-earnings` | PayrollAccess.canPrepare | `add` |
| POST | `/api/v1/hr/recurring-earnings/{id}/pause` | PayrollAccess.canPrepare | `pause` |
| POST | `/api/v1/hr/recurring-earnings/{id}/resume` | PayrollAccess.canPrepare | `resume` |
| POST | `/api/v1/hr/recurring-earnings/{id}/cancel` | PayrollAccess.canPrepare | `cancel` |
| POST | `/api/v1/hr/recurring-earnings/{id}/amount` | PayrollAccess.canPrepare | `amount` |

## ReportController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/reports/workforce` | hasAnyAuthority('HR_REPORT_READ') | `workforce` |
| GET | `/api/v1/hr/reports/time` | hasAnyAuthority('HR_REPORT_READ') | `time` |
| GET | `/api/v1/hr/reports/payroll` | hasAnyAuthority('HR_REPORT_READ') | `payroll` |
| GET | `/api/v1/hr/reports/compliance` | hasAnyAuthority('HR_REPORT_READ') | `compliance` |

## RetentionController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/retention` | hasAuthority('HR_MANAGE') or PayrollAccess.canRead | `view` |
| PUT | `/api/v1/hr/retention` | PayrollAccess.canConfigure | `set` |
| POST | `/api/v1/hr/retention/employees/{id}/anonymise` | hasAuthority('HR_MANAGE') and hasAuthority('HR_SENSITIVE_READ') | `anonymise` |

## SavedReportController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/saved-reports` | hasAnyAuthority('HR_REPORT_READ') | `mine` |
| POST | `/api/v1/hr/saved-reports` | hasAnyAuthority('HR_REPORT_READ') | `save` |
| PUT | `/api/v1/hr/saved-reports/{id}` | hasAnyAuthority('HR_REPORT_READ') | `update` |
| GET | `/api/v1/hr/saved-reports/colleagues` | hasAnyAuthority('HR_REPORT_READ') | `colleagues` |
| PUT | `/api/v1/hr/saved-reports/{id}/shares` | hasAnyAuthority('HR_REPORT_READ') | `share` |
| DELETE | `/api/v1/hr/saved-reports/{id}/shares/me` | hasAnyAuthority('HR_REPORT_READ') | `leave` |
| DELETE | `/api/v1/hr/saved-reports/{id}` | hasAnyAuthority('HR_REPORT_READ') | `delete` |

## TaxCertificateController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/tax-certificates/settings` | PayrollAccess.canExport | `settings` |
| PUT | `/api/v1/hr/tax-certificates/settings` | PayrollAccess.canConfigure | `saveSettings` |
| GET | `/api/v1/hr/tax-certificates/reconciliation` | PayrollAccess.canExport | `reconciliation` |
| GET | `/api/v1/hr/tax-certificates/issued` | PayrollAccess.canExport | `issued` |
| GET | `/api/v1/hr/tax-certificates/mine` | signed in | `mine` |
| GET | `/api/v1/hr/tax-certificates/mine/{id}/pdf` | signed in | `minePdf` |
| GET | `/api/v1/hr/tax-certificates/{id}` | PayrollAccess.canExport | `get` |
| GET | `/api/v1/hr/tax-certificates/{id}/pdf` | PayrollAccess.canExport | `pdf` |
| POST | `/api/v1/hr/tax-certificates/issue` | hasAuthority('PAYROLL_CERTIFICATE_ISSUE') | `issue` |
| POST | `/api/v1/hr/tax-certificates/{id}/cancel` | hasAuthority('PAYROLL_CERTIFICATE_ISSUE') | `cancel` |
| POST | `/api/v1/hr/tax-certificates/release` | hasAuthority('PAYROLL_CERTIFICATE_ISSUE') | `release` |
| GET | `/api/v1/hr/tax-certificates/export.csv` | PayrollAccess.canExport | `export` |
| GET | `/api/v1/hr/tax-certificates/easyfile/check` | PayrollAccess.canExport | `easyFileCheck` |
| GET | `/api/v1/hr/tax-certificates/export.easyfile.csv` | PayrollAccess.canExport | `easyFile` |

## TaxYearAdminController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/hr/tax-years` | hasRole('SUPERADMIN') | `list` |
| PUT | `/api/v1/admin/hr/tax-years` | hasRole('SUPERADMIN') | `saveDraft` |
| POST | `/api/v1/admin/hr/tax-years/{taxYear}/approve` | hasRole('SUPERADMIN') | `approve` |
| DELETE | `/api/v1/admin/hr/tax-years/{taxYear}` | hasRole('SUPERADMIN') | `discard` |

## TrainingReportController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/training-report` | hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') | `report` |
| GET | `/api/v1/hr/training-report/file.csv` | hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') | `csv` |

## TravelElectionController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/travel-election` | PayrollAccess.canRead | `view` |
| PUT | `/api/v1/hr/travel-election/employees/{employeeId}` | PayrollAccess.canConfigure | `set` |

## UifDeclarationController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/uif-declaration/settings` | PayrollAccess.canRead | `settings` |
| PUT | `/api/v1/hr/uif-declaration/settings` | PayrollAccess.canConfigure | `save` |
| GET | `/api/v1/hr/emp201/{id}/uif-declaration/check` | PayrollAccess.canExport | `check` |
| GET | `/api/v1/hr/emp201/{id}/uif-declaration` | PayrollAccess.canExport | `download` |

## UifWorksheetController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| GET | `/api/v1/hr/emp201/{id}/uif-worksheet` | PayrollAccess.canExport | `download` |

## HrEmployeePortalController

| Method | Path | Right | Handler |
| --- | --- | --- | --- |
| POST | `/api/v1/hr/portal/auth/register` | none declared | `register` |
| POST | `/api/v1/hr/portal/auth/login` | none declared | `login` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/profile` | hasAuthority('PORTAL_USER') | `getMyProfile` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/payslips` | hasAuthority('PORTAL_USER') | `getMyPayslips` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/tax-certificates` | hasAuthority('PORTAL_USER') | `getMyTaxCertificates` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/tax-certificates/{certificateId}/pdf` | hasAuthority('PORTAL_USER') | `getMyTaxCertificatePdf` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/leave-balances` | hasAuthority('PORTAL_USER') | `getMyLeaveBalances` |
| GET | `/api/v1/hr/portal/employees/{employeeId}/leave-requests` | hasAuthority('PORTAL_USER') | `getMyLeaveRequests` |
| POST | `/api/v1/hr/portal/employees/{employeeId}/leave-requests` | hasAuthority('PORTAL_USER') | `submitMyLeaveRequest` |
