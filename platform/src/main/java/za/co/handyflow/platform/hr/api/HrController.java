package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import za.co.handyflow.platform.shared.BusinessTime;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.*;
import za.co.handyflow.platform.hr.domain.model.*;
import za.co.handyflow.platform.hr.domain.repository.*;
import za.co.handyflow.platform.hr.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "HR & Payroll", description = "Employee management, leave, payroll and SARS compliance")
public class HrController {

    private final HrService              hrService;
    private final PayrollService         payrollService;
    private final za.co.handyflow.platform.hr.application.internal.HrUserRightsReviewService userRightsReviewService;
    private final PayslipPdfGenerator    payslipPdfGenerator;
    private final HrPayslipRepository    payslipRepo;
    private final HrEmployeeRepository   employeeRepo;
    private final HrPayRunRepository     payRunRepo;
    private final HrEmp201Repository     emp201Repo;
    private final Emp201Merge            emp201Merge;
    private final Emp201PdfGenerator     emp201PdfGenerator;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final HrEmployeePortalAuthService hrEmployeePortalAuthService;
    private final StatutoryRulesService  statutoryRulesService;
    private final za.co.handyflow.platform.hr.application.internal.TaxYearAdminService taxYearAdminService;
    private final MedicalSchemeService   medicalSchemeService;
    private final PayrollImpactService   payrollImpactService;
    private final PayrollControlService  payrollControlService;
    private final EmployeeViewService   employeeViewService;
    private final EmployeeChangeService employeeChangeService;
    private final EmployeeAuditService  employeeAuditService;
    private final LeaveService          leaveService;
    private final za.co.handyflow.platform.hr.application.internal.TerminationApprovalService terminationApproval;
    private final za.co.handyflow.platform.hr.application.internal.EmployeeStatusChangeService statusChanges;

    // ── Employees ─────────────────────────────────────────────────────────────

    @GetMapping("/employees")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ','PAYROLL_RUN','PAYROLL_PREPARE','PAYROLL_APPROVE') or @hrManagerAccess.isManager(authentication)")
    @Operation(summary = "List employees. Personal data and pay are left out unless the caller holds the permission. expiringWithin (days) lists people whose work permit or passport ends within that many days, for callers who may see personal data")
    public ResponseEntity<ApiResponse<Page<EmployeeViewResponse>>> getEmployees(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer expiringWithin,
            @PageableDefault(size = 50) Pageable pageable,
            Authentication authentication, Principal principal) {
        if (expiringWithin != null)
            return ResponseEntity.ok(ApiResponse.success(employeeViewService.listExpiring(TenantContext.getTenantIdAsObject(), status, search, expiringWithin,
                    java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")), pageable, HrAccess.held(authentication))));
        return ResponseEntity.ok(ApiResponse.success(employeeViewService.list(
                TenantContext.getTenantIdAsObject(), status, search, pageable, HrAccess.held(authentication), resolveUserId(principal))));
    }

    @GetMapping("/employees/{id}")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','HR_TEAM_READ') or @hrManagerAccess.isManager(authentication)")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> getEmployee(
            @PathVariable UUID id, Authentication authentication, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(employeeViewService.get(
                TenantContext.getTenantIdAsObject(), id, HrAccess.held(authentication), resolveUserId(principal))));
    }

    @PostMapping("/employees")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Register a new employee — seeds BCEA leave balances automatically")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> createEmployee(
            @Valid @RequestBody CreateEmployeeRequest req, Authentication authentication, Principal principal) {
        EmployeeResponse created = hrService.createEmployee(TenantContext.getTenantIdAsObject(), req);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Employee registered",
                employeeViewService.get(TenantContext.getTenantIdAsObject(), created.id(), HrAccess.held(authentication), resolveUserId(principal))));
    }

    @PutMapping("/employees/{id}")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Update contact and job details. Pay and bank details change through a request that someone else approves")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> updateEmployee(
            @PathVariable UUID id, @RequestBody UpdateEmployeeRequest req, Authentication authentication, Principal principal) {
        var held = HrAccess.held(authentication);
        UUID actor = resolveUserId(principal);
        hrService.updateDetails(TenantContext.getTenantIdAsObject(), id, req, HrAccess.sensitive(held), actor);
        return ResponseEntity.ok(ApiResponse.success("Employee updated",
                employeeViewService.get(TenantContext.getTenantIdAsObject(), id, held, actor)));
    }

    @PostMapping("/employees/{id}/terminate")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Terminate an employee — last day worked and a reason are required")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> terminateEmployee(
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam String reason,
            @RequestParam(required = false) String endType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate noticeGivenOn,
            Authentication authentication, Principal principal) {
        UUID actor = resolveUserId(principal);
        var outcome = terminationApproval.request(TenantContext.getTenantIdAsObject(), id, endDate, reason, endType, noticeGivenOn, actor);
        var view = employeeViewService.get(TenantContext.getTenantIdAsObject(), id, HrAccess.held(authentication), actor);
        if (outcome.pending())
            return ResponseEntity.ok(ApiResponse.success("Sent for approval. The employee stays active until another HR manager approves the termination.", view));
        return ResponseEntity.ok(ApiResponse.success(String.join(" ", java.util.stream.Stream.concat(java.util.stream.Stream.of("Employee terminated."), outcome.done().followUp().stream()).toList()), view));
    }

    @GetMapping("/terminations/pending")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Terminations waiting for a second HR manager")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.hr.application.internal.TerminationApprovalService.Pending>>> pendingTerminations() {
        return ResponseEntity.ok(ApiResponse.success(terminationApproval.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/terminations/{requestId}/approve")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Approve a termination someone else asked for. It takes effect now")
    public ResponseEntity<ApiResponse<String>> approveTermination(
            @PathVariable UUID requestId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        var done = terminationApproval.approve(TenantContext.getTenantIdAsObject(), requestId, req == null ? null : req.note(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success(String.join(" ", java.util.stream.Stream.concat(java.util.stream.Stream.of("Employee terminated."), done.followUp().stream()).toList()), "APPROVED"));
    }

    @PostMapping("/terminations/{requestId}/reject")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Decline a termination request. A reason is required")
    public ResponseEntity<ApiResponse<String>> rejectTermination(
            @PathVariable UUID requestId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        terminationApproval.reject(TenantContext.getTenantIdAsObject(), requestId, req == null ? null : req.note(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success("Termination declined", "REJECTED"));
    }

    @PostMapping("/terminations/{requestId}/cancel")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Withdraw a termination request you made")
    public ResponseEntity<ApiResponse<String>> cancelTermination(@PathVariable UUID requestId, Principal principal) {
        terminationApproval.cancel(TenantContext.getTenantIdAsObject(), requestId, resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success("Termination request withdrawn", "CANCELLED"));
    }

    public record StatusChangeRequest(String toStatus, String reason, boolean emergency) {}

    public record StatusReviewRequest(boolean confirm, String note) {}

    @PostMapping("/employees/{id}/status-change")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Suspend or reinstate an employee. Another HR manager must approve; an emergency security or safety suspension takes effect now and needs independent review within one business day")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.hr.application.internal.EmployeeStatusChangeService.Outcome>> changeStatus(
            @PathVariable UUID id, @RequestBody StatusChangeRequest req, Principal principal) {
        var outcome = statusChanges.request(TenantContext.getTenantIdAsObject(), id, req.toStatus(), req.reason(), req.emergency(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success(outcome.applied() ? "Status changed" : "Waiting for another HR manager to approve", outcome));
    }

    @GetMapping("/status-changes/waiting")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Status changes waiting for approval, and emergency suspensions waiting for independent review (overdue ones flagged)")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.hr.application.internal.EmployeeStatusChangeService.Waiting>> statusChangesWaiting() {
        return ResponseEntity.ok(ApiResponse.success(statusChanges.waiting(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/status-changes/{requestId}/approve")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Approve a status change someone else asked for. It takes effect now")
    public ResponseEntity<ApiResponse<String>> approveStatusChange(
            @PathVariable UUID requestId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        statusChanges.approve(TenantContext.getTenantIdAsObject(), requestId, req == null ? null : req.note(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success("Status changed", "APPLIED"));
    }

    @PostMapping("/status-changes/{requestId}/reject")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Decline a status change. A reason is required")
    public ResponseEntity<ApiResponse<String>> rejectStatusChange(
            @PathVariable UUID requestId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        statusChanges.reject(TenantContext.getTenantIdAsObject(), requestId, req == null ? null : req.note(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success("Status change declined", "REJECTED"));
    }

    @PostMapping("/status-changes/{requestId}/cancel")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Withdraw a status change you asked for")
    public ResponseEntity<ApiResponse<String>> cancelStatusChange(@PathVariable UUID requestId, Principal principal) {
        statusChanges.cancel(TenantContext.getTenantIdAsObject(), requestId, resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success("Status change withdrawn", "CANCELLED"));
    }

    @PostMapping("/status-changes/{requestId}/review")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Independent review of an emergency suspension: confirm it, or reverse it (the employee is reinstated)")
    public ResponseEntity<ApiResponse<String>> reviewEmergencySuspension(
            @PathVariable UUID requestId, @RequestBody StatusReviewRequest req, Principal principal) {
        statusChanges.review(TenantContext.getTenantIdAsObject(), requestId, req.confirm(), req.note(), resolveUserId(principal));
        return ResponseEntity.ok(ApiResponse.success(req.confirm() ? "Suspension confirmed" : "Suspension reversed", req.confirm() ? "CONFIRMED" : "REVERSED"));
    }

    @PutMapping("/employees/{id}/manager")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Set or remove the manager of an employee. A person cannot report to themselves or to their own team")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> setManager(
            @PathVariable UUID id, @RequestBody SetManagerRequest req, Authentication authentication, Principal principal) {
        UUID actor = resolveUserId(principal);
        hrService.setManager(TenantContext.getTenantIdAsObject(), id, req.managerId(), actor);
        return ResponseEntity.ok(ApiResponse.success("Manager updated",
                employeeViewService.get(TenantContext.getTenantIdAsObject(), id, HrAccess.held(authentication), actor)));
    }

    @PutMapping("/employees/{id}/user-link")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Link an employee to a staff login, so a manager sees their own team")
    public ResponseEntity<ApiResponse<EmployeeViewResponse>> linkUser(
            @PathVariable UUID id, @RequestBody LinkUserRequest req, Authentication authentication, Principal principal) {
        UUID actor = resolveUserId(principal);
        hrService.linkUser(TenantContext.getTenantIdAsObject(), id, req.userId(), actor);
        return ResponseEntity.ok(ApiResponse.success("Login link updated",
                employeeViewService.get(TenantContext.getTenantIdAsObject(), id, HrAccess.held(authentication), actor)));
    }

    @GetMapping("/employees/{id}/audit")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','HR_SENSITIVE_READ','HR_COMPENSATION_APPROVE')")
    @Operation(summary = "What was done to an employee record, and who looked at personal data or pay")
    public ResponseEntity<ApiResponse<List<EmployeeAuditResponse>>> employeeAudit(@PathVariable UUID id) {
        hrService.getEmployee(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success(employeeAuditService.history(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Pay and bank changes ──────────────────────────────────────────────────

    @PostMapping("/employees/{id}/changes/compensation")
    @PreAuthorize("hasAuthority('HR_COMPENSATION_MANAGE')")
    @Operation(summary = "Ask for a change to salary, allowances or pay frequency. It takes effect once someone else approves it")
    public ResponseEntity<ApiResponse<EmployeeChangeResponse>> requestCompensation(
            @PathVariable UUID id, @RequestBody CompensationChangeRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Change requested",
                employeeChangeService.requestCompensation(TenantContext.getTenantIdAsObject(), id, req, resolveUserId(principal))));
    }

    @PostMapping("/employees/{id}/changes/bank")
    @PreAuthorize("hasAuthority('HR_COMPENSATION_MANAGE')")
    @Operation(summary = "Ask for a change to bank details. It takes effect once someone else approves it")
    public ResponseEntity<ApiResponse<EmployeeChangeResponse>> requestBank(
            @PathVariable UUID id, @RequestBody BankChangeRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Change requested",
                employeeChangeService.requestBank(TenantContext.getTenantIdAsObject(), id, req, resolveUserId(principal))));
    }

    @GetMapping("/employees/{id}/changes")
    @PreAuthorize("hasAnyAuthority('HR_COMPENSATION_READ','HR_COMPENSATION_MANAGE','HR_COMPENSATION_APPROVE')")
    public ResponseEntity<ApiResponse<List<EmployeeChangeResponse>>> employeeChanges(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(employeeChangeService.forEmployee(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/employee-changes/pending")
    @PreAuthorize("hasAnyAuthority('HR_COMPENSATION_READ','HR_COMPENSATION_MANAGE','HR_COMPENSATION_APPROVE')")
    @Operation(summary = "Pay and bank changes waiting for a decision")
    public ResponseEntity<ApiResponse<List<EmployeeChangeResponse>>> pendingChanges() {
        return ResponseEntity.ok(ApiResponse.success(employeeChangeService.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/employee-changes/{changeId}/approve")
    @PreAuthorize("hasAuthority('HR_COMPENSATION_APPROVE')")
    public ResponseEntity<ApiResponse<EmployeeChangeResponse>> approveChange(
            @PathVariable UUID changeId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Change approved", employeeChangeService.approve(
                TenantContext.getTenantIdAsObject(), changeId, req == null ? null : req.note(), resolveUserId(principal))));
    }

    @PostMapping("/employee-changes/{changeId}/reject")
    @PreAuthorize("hasAuthority('HR_COMPENSATION_APPROVE')")
    public ResponseEntity<ApiResponse<EmployeeChangeResponse>> rejectChange(
            @PathVariable UUID changeId, @RequestBody(required = false) ChangeDecisionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Change rejected", employeeChangeService.reject(
                TenantContext.getTenantIdAsObject(), changeId, req == null ? null : req.note(), resolveUserId(principal))));
    }

    @PostMapping("/employee-changes/{changeId}/cancel")
    @PreAuthorize("hasAuthority('HR_COMPENSATION_MANAGE')")
    public ResponseEntity<ApiResponse<EmployeeChangeResponse>> cancelChange(@PathVariable UUID changeId, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Change cancelled", employeeChangeService.cancel(
                TenantContext.getTenantIdAsObject(), changeId, resolveUserId(principal))));
    }

    @GetMapping("/employees/access-review")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "What the employee-security migration gave each role, and which roles lost sight of personal data or pay")
    public ResponseEntity<ApiResponse<EmployeeAccessReviewResponse>> employeeAccessReview() {
        List<EmployeeAccessReviewResponse.Role> roles = jdbc.query("""
                SELECT role_id, role_name, users_in_role, legacy_held, granted, needs_review, note
                FROM hr_employee_access_review WHERE tenant_id = ? ORDER BY needs_review DESC, role_name""",
                (rs, i) -> new EmployeeAccessReviewResponse.Role((UUID) rs.getObject("role_id"), rs.getString("role_name"),
                        rs.getInt("users_in_role"), rs.getString("legacy_held"), rs.getString("granted"),
                        rs.getBoolean("needs_review"), rs.getString("note")),
                TenantContext.getTenantIdAsObject().getValue());
        return ResponseEntity.ok(ApiResponse.success(new EmployeeAccessReviewResponse(
                (int) roles.stream().filter(EmployeeAccessReviewResponse.Role::needsReview).count(), roles)));
    }

    // ── Leave ─────────────────────────────────────────────────────────────────

    @GetMapping("/employees/{id}/leave-balances")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE')")
    public ResponseEntity<ApiResponse<List<LeaveBalanceResponse>>> getLeaveBalances(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int year) {
        int leaveYear = year == 0 ? BusinessTime.sastToday().getYear() : year;
        return ResponseEntity.ok(ApiResponse.success(
                hrService.getLeaveBalances(TenantContext.getTenantIdAsObject(), id, leaveYear)));
    }

    @GetMapping("/leave-policy")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE','LEAVE_ADJUST')")
    @Operation(summary = "The company's limit on carrying annual leave into a new year, if it has one")
    public ResponseEntity<ApiResponse<LeavePolicyDtos.PolicyView>> leavePolicy() {
        return ResponseEntity.ok(ApiResponse.success(leaveService.policy(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/leave-policy")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Set or remove the limit on carrying annual leave into a new year. Starts from next year at the earliest; the agreement that allows forfeiting leave must be named")
    public ResponseEntity<ApiResponse<LeavePolicyDtos.PolicyView>> updateLeavePolicy(@RequestBody LeavePolicyDtos.PolicyRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Leave policy saved", leaveService.updatePolicy(TenantContext.getTenantIdAsObject(), req, resolveUserId(principal))));
    }

    @GetMapping("/leave-policy/at-risk")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_ADJUST')")
    @Operation(summary = "Employees who would lose annual leave at the next rollover if they took no more")
    public ResponseEntity<ApiResponse<LeavePolicyDtos.AtRiskReport>> leaveAtRisk() {
        return ResponseEntity.ok(ApiResponse.success(leaveService.atRisk(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/employees/{id}/leave-statement")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE','LEAVE_ADJUST')")
    @Operation(summary = "Leave balances for a year and every movement behind them")
    public ResponseEntity<ApiResponse<LeaveStatementResponse>> leaveStatement(
            @PathVariable UUID id, @RequestParam(defaultValue = "0") int year) {
        int leaveYear = year == 0 ? BusinessTime.sastToday().getYear() : year;
        return ResponseEntity.ok(ApiResponse.success(leaveService.statement(TenantContext.getTenantIdAsObject(), id, leaveYear)));
    }

    @GetMapping("/leave-requests")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE','LEAVE_APPROVE') or @hrManagerAccess.isManager(authentication)")
    @Operation(summary = "List leave requests, optionally filter by status. A line manager sees only the requests of their direct reports")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponse>>> getLeaveRequests(
            @RequestParam(required = false) String status,
            @PageableDefault(size = 100) Pageable pageable, Authentication authentication, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(hrService.getLeaveRequests(
                TenantContext.getTenantIdAsObject(), status, pageable, HrAccess.held(authentication), resolveUserId(principal))));
    }

    @PostMapping("/employees/{id}/leave-requests")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','LEAVE_APPROVE')")
    @Operation(summary = "Submit a leave request for an employee")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> submitLeaveRequest(
            @PathVariable UUID id,
            @Valid @RequestBody SubmitLeaveRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Leave request submitted",
                hrService.submitLeaveRequest(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/leave-requests/{id}/approve")
    @PreAuthorize("hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE') or @hrManagerAccess.isManager(authentication)")
    @Operation(summary = "Approve a leave request. The days held for it become days taken")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> approveLeave(
            @PathVariable UUID id, @RequestParam(required = false) String reason, Principal principal, Authentication authentication) {
        // FIX: was passing null as approverId — approval audit trail was broken
        UUID approverId = resolveUserId(principal);
        return ResponseEntity.ok(ApiResponse.success("Leave approved",
                leaveService.approve(TenantContext.getTenantIdAsObject(), id, approverId, HrAccess.held(authentication), reason)));
    }

    @PostMapping("/leave-requests/{id}/reject")
    @PreAuthorize("hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE') or @hrManagerAccess.isManager(authentication)")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> rejectLeave(
            @PathVariable UUID id,
            @RequestParam(required = false) String reason,
            Principal principal, Authentication authentication) {
        UUID approverId = resolveUserId(principal);
        return ResponseEntity.ok(ApiResponse.success("Leave rejected",
                leaveService.reject(TenantContext.getTenantIdAsObject(), id, approverId, reason, HrAccess.held(authentication))));
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE','LEAVE_ADJUST') or @hrManagerAccess.isManager(authentication)")
    @Operation(summary = "Cancel a waiting request, or approved leave. A line manager (no leave right needed) may cancel a direct report's request, and approved leave that has not finished, with a reason once it has started. Leave that has finished needs LEAVE_ADJUST. The service checks this request's employee reports to the caller")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> cancelLeave(
            @PathVariable UUID id, @RequestBody(required = false) LeaveCancelRequest req,
            Principal principal, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success("Leave cancelled", leaveService.cancel(
                TenantContext.getTenantIdAsObject(), id, resolveUserId(principal), req == null ? null : req.reason(), HrAccess.held(authentication))));
    }

    @PostMapping("/employees/{id}/leave-adjustments")
    @PreAuthorize("hasAuthority('LEAVE_ADJUST')")
    @Operation(summary = "Add days to or take days off a leave balance, with a reason")
    public ResponseEntity<ApiResponse<LeaveStatementResponse.Entry>> adjustLeave(
            @PathVariable UUID id, @RequestBody LeaveAdjustmentRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Adjustment recorded",
                leaveService.adjust(TenantContext.getTenantIdAsObject(), id, req, resolveUserId(principal))));
    }

    // ── Disciplinary ──────────────────────────────────────────────────────────

    @GetMapping("/employees/{id}/disciplinary")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE')")
    public ResponseEntity<ApiResponse<List<DisciplinaryResponse>>> getDisciplinary(
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                hrService.getDisciplinary(TenantContext.getTenantIdAsObject(), id)));
    }

    // Older entry point. Employee relations (ErController) is where cases are run; this opens a case that has been reported, nothing more.
    @PostMapping("/employees/{id}/disciplinary")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Add a disciplinary record — verbal warning, written warning, NTA, dismissal")
    public ResponseEntity<ApiResponse<DisciplinaryResponse>> addDisciplinary(
            @PathVariable UUID id,
            @Valid @RequestBody AddDisciplinaryRequest req,
            Principal principal) {
        // FIX: was passing null — issuedBy was never recorded
        UUID issuedBy = resolveUserId(principal);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Disciplinary record added",
                hrService.addDisciplinary(TenantContext.getTenantIdAsObject(), id, req, issuedBy)));
    }

    // ── Pay runs ──────────────────────────────────────────────────────────────

    @GetMapping("/pay-runs")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    public ResponseEntity<ApiResponse<Page<PayRunResponse>>> getPayRuns(
            @PageableDefault(size = 24) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                payrollService.getPayRuns(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @PostMapping("/pay-runs")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Create a new pay run draft for a pay period")
    public ResponseEntity<ApiResponse<PayRunResponse>> createPayRun(
            @Valid @RequestBody CreatePayRunRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Pay run created",
                payrollService.createPayRun(TenantContext.getTenantIdAsObject(), req)));
    }

    @PostMapping("/pay-runs/{id}/process")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Calculate a pay run. It then waits for a second person to approve it.")
    public ResponseEntity<ApiResponse<PayRunResponse>> processPayRun(@PathVariable UUID id, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay run calculated",
                payrollService.processPayRun(TenantContext.getTenantIdAsObject(), id, resolveUserId(principal))));
    }

    @GetMapping("/pay-runs/{id}/review")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    @Operation(summary = "What to check before approving a pay run: errors that block approval and warnings")
    public ResponseEntity<ApiResponse<PayRunReviewResponse>> reviewPayRun(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(payrollControlService.review(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/pay-runs/{id}/warnings")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    @Operation(summary = "The points to check from the last calculation of a pay run")
    public ResponseEntity<ApiResponse<List<String>>> payRunWarnings(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(payrollService.getRunWarnings(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/pay-runs/{id}/warnings/by-person")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    @Operation(summary = "The points from the last calculation of a pay run that are about one person each, so a payslip can show its own")
    public ResponseEntity<ApiResponse<List<PersonPoints>>> payRunPointsByPerson(@PathVariable UUID id) {
        List<PersonPoints> out = payrollService.getRunPointsByPerson(TenantContext.getTenantIdAsObject(), id).entrySet().stream()
                .map(e -> new PersonPoints(e.getKey(), e.getValue())).toList();
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(out));
    }

    public record PersonPoints(UUID employeeId, List<String> points) {}

    @PostMapping("/pay-runs/{id}/approve")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canApprove(authentication)")
    @Operation(summary = "Approve a calculated pay run. The person who calculated it cannot, unless the business allows it.")
    public ResponseEntity<ApiResponse<PayRunResponse>> approvePayRun(
            @PathVariable UUID id, @Valid @RequestBody(required = false) PayRunActionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay run approved",
                payrollControlService.approve(TenantContext.getTenantIdAsObject(), id, resolveUserId(principal), req == null ? null : req.note())));
    }

    @PostMapping("/pay-runs/{id}/send-back")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canApprove(authentication)")
    @Operation(summary = "Send a calculated or approved pay run back to draft, with a reason")
    public ResponseEntity<ApiResponse<PayRunResponse>> sendBackPayRun(
            @PathVariable UUID id, @Valid @RequestBody(required = false) PayRunActionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay run sent back",
                payrollControlService.sendBack(TenantContext.getTenantIdAsObject(), id, resolveUserId(principal), req == null ? null : req.note())));
    }

    @PostMapping("/pay-runs/{id}/cancel")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Cancel a draft pay run that will not be paid, with a reason. Its overtime claims are released.")
    public ResponseEntity<ApiResponse<PayRunResponse>> cancelPayRun(
            @PathVariable UUID id, @Valid @RequestBody(required = false) PayRunActionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay run cancelled",
                payrollControlService.cancel(TenantContext.getTenantIdAsObject(), id, resolveUserId(principal), req == null ? null : req.note())));
    }

    @PostMapping("/pay-runs/{id}/finalise")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canFinalise(authentication)")
    @Operation(summary = "Finalise and lock an approved pay run. Payslips are then shown to employees.")
    public ResponseEntity<ApiResponse<PayRunResponse>> finalisePayRun(
            @PathVariable UUID id, @Valid @RequestBody(required = false) PayRunActionRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Pay run finalised",
                payrollControlService.finalise(TenantContext.getTenantIdAsObject(), id, resolveUserId(principal), req == null ? null : req.note())));
    }

    @GetMapping("/pay-runs/{id}/history")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    @Operation(summary = "Who calculated, approved, sent back and finalised a pay run, and when")
    public ResponseEntity<ApiResponse<List<PayRunEventResponse>>> payRunHistory(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(payrollControlService.events(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/payroll/settings")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    public ResponseEntity<ApiResponse<PayrollSettingsResponse>> payrollSettings() {
        return ResponseEntity.ok(ApiResponse.success(payrollControlService.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/payroll/settings")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Choose whether one person may calculate and approve the same pay run")
    public ResponseEntity<ApiResponse<PayrollSettingsResponse>> updatePayrollSettings(
            @Valid @RequestBody PayrollSettingsRequest req, Principal principal) {
        UUID actor = resolveUserId(principal);
        PayrollSettingsResponse saved = payrollControlService.updateSettings(TenantContext.getTenantIdAsObject(), req.allowSelfApproval(), actor);
        if (req.bankFileSecondCheck() != null || req.nominatedBranch() != null || req.nominatedAccount() != null)
            saved = payrollControlService.updateBankFileSettings(TenantContext.getTenantIdAsObject(), req.bankFileSecondCheck(), req.nominatedBranch(), req.nominatedAccount(), actor);
        if (req.taxMethod() != null)
            saved = payrollControlService.updateTaxMethod(TenantContext.getTenantIdAsObject(), req.taxMethod(), actor);
        if (req.etiEnabled() != null)
            saved = payrollControlService.updateEti(TenantContext.getTenantIdAsObject(), req.etiEnabled(), actor);
        if (req.sdlWideBase() != null)
            saved = payrollControlService.updateSdlBase(TenantContext.getTenantIdAsObject(), req.sdlWideBase(), actor);
        return ResponseEntity.ok(ApiResponse.success("Payroll settings saved", saved));
    }

    @GetMapping("/payroll/access-ending")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Roles that lose payroll access when the old permissions stop working")
    public ResponseEntity<ApiResponse<PayrollAccessEndingResponse>> payrollAccessEnding() {
        return ResponseEntity.ok(ApiResponse.success(payrollControlService.accessEnding(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/payroll/access-review")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "What the payroll permissions migration gave each role, and which roles need a decision")
    public ResponseEntity<ApiResponse<PayrollAccessReviewResponse>> payrollAccessReview() {
        return ResponseEntity.ok(ApiResponse.success(payrollControlService.accessReview(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/pay-runs/{id}/payslips")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    public ResponseEntity<ApiResponse<List<PayslipResponse>>> getPayRunPayslips(
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                payrollService.getPayRunPayslips(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/employees/{id}/payslips")
    // Payroll or pay access reads anyone's; everyone else only their own, and only issued ones. Checked in the method, because ownership is not known to the guard.
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "An employee's payslips. Payroll and pay access see all; anyone else only their own issued payslips")
    public ResponseEntity<ApiResponse<List<PayslipResponse>>> getEmployeePayslips(
            @PathVariable UUID id, Authentication authentication, Principal principal) {
        var tenantId = TenantContext.getTenantIdAsObject();
        boolean staff = HrAccess.staffMayReadPayslips(HrAccess.held(authentication), BusinessTime.sastToday());
        if (!staff && !isOwnEmployee(tenantId, principal, id))
            throw new org.springframework.security.access.AccessDeniedException("You can only see your own payslips.");
        return ResponseEntity.ok(ApiResponse.success(payrollService.getEmployeePayslips(tenantId, id, !staff)));
    }

    // ── SARS compliance ───────────────────────────────────────────────────────

    @GetMapping("/emp201")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "List EMP201 monthly employer declarations")
    public ResponseEntity<ApiResponse<List<Emp201Response>>> getEmp201s() {
        return ResponseEntity.ok(ApiResponse.success(
                payrollService.getEmp201s(TenantContext.getTenantIdAsObject())));
    }

    // ── PDF downloads ─────────────────────────────────────────────────────────

    @GetMapping("/payslips/{id}/pdf")
    // Payroll or pay access reads any payslip; everyone else only their own, once its run is issued. Checked below, not by the guard.
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Download payslip as PDF")
    public ResponseEntity<byte[]> downloadPayslip(@PathVariable UUID id, Authentication authentication, Principal principal) {
        var tenantId = TenantContext.getTenantIdAsObject();
        HrPayslip  slip = payslipRepo.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", id.toString()));
        HrEmployee emp  = employeeRepo.findActiveById(tenantId, slip.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", slip.getEmployeeId().toString()));
        HrPayRun   run  = payRunRepo.findByTenantAndId(tenantId, slip.getPayRunId())
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", slip.getPayRunId().toString()));
        if (!HrAccess.mayReadPayslip(HrAccess.held(authentication), isOwnEmployee(tenantId, principal, emp.getId()),
                PayRunWorkflowRules.isIssued(run.getStatus()), BusinessTime.sastToday()))
            throw new ResourceNotFoundException("Payslip", id.toString());

        // Leave balances as they stand today, for current staff only. A payslip is never refused because leave could not be read.
        java.time.LocalDate today = za.co.handyflow.platform.shared.BusinessTime.sastToday();
        List<za.co.handyflow.platform.hr.dto.LeaveBalanceResponse> leave = List.of();
        if ("ACTIVE".equals(emp.getStatus())) {
            try {
                leave = leaveService.balances(tenantId, emp.getId(), today.getYear());
            } catch (RuntimeException e) {
                leave = List.of();
            }
        }
        byte[] pdf = payslipPdfGenerator.generate(tenantId, slip, emp, run, leave, today);

        return ResponseEntity.ok()
                .header("Content-Type", "application/pdf")
                .header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"Payslip "
                        + emp.getEmployeeNumber() + " " + run.getPayRunNumber() + ".pdf\"")
                .body(pdf);
    }

    @PostMapping("/employees/{id}/portal-invite")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE')")
    @Operation(summary = "Invite an employee to the self-service portal — emails them a registration link")
    public ResponseEntity<ApiResponse<Void>> invitePortalAccess(
            @PathVariable UUID id,
            @RequestBody(required = false) HrPortalInviteRequest req,
            Principal principal) {
        String inviteEmail = req != null ? req.inviteEmail() : null;
        UUID invitedBy = resolveUserId(principal);
        hrEmployeePortalAuthService.createInvite(
                TenantContext.getTenantIdAsObject(), id, inviteEmail, invitedBy);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Portal invite sent", null));
    }

    @GetMapping("/emp201/{id}/pdf")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canExport(authentication)")
    @Operation(summary = "Download EMP201 monthly declaration as PDF")
    public ResponseEntity<byte[]> downloadEmp201(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        HrEmp201 emp201 = emp201Repo.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("EMP201", id.toString()));
        List<HrPayRun> payRuns = emp201Merge.runsOf(tenantId, emp201).stream().filter(r -> !"CANCELLED".equals(r.getStatus())).toList();
        if (!emp201Merge.allIssued(tenantId, emp201))
            throw new IllegalStateException("The EMP201 can be exported once its pay runs have been finalised.");
        int employeeCount = payRuns.isEmpty() ? 0 : emp201Repo.employeesInRuns(payRuns.stream().map(HrPayRun::getId).toList());
        String runLabel = payRuns.isEmpty() ? null : payRuns.stream().map(HrPayRun::getPayRunNumber).sorted().collect(java.util.stream.Collectors.joining(", "));

        byte[] pdf = emp201PdfGenerator.generate(tenantId, emp201, runLabel, employeeCount);

        String period = emp201.getPeriodEnd()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM"));
        return ResponseEntity.ok()
                .header("Content-Type", "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"EMP201-" + period + ".pdf\"")
                .body(pdf);
    }


    @GetMapping("/access-review/user-rights")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','ROLE_MANAGE')")
    @Operation(summary = "Roles that no longer reach HR now that the general user rights do not open it")
    public ResponseEntity<ApiResponse<HrUserRightsReviewResponse>> userRightsReview() {
        return ResponseEntity.ok(ApiResponse.success(userRightsReviewService.review(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/org-chart")
    @PreAuthorize("hasAnyAuthority('HR_READ','HR_MANAGE')")
    @Operation(summary = "Flat list of active employees with manager links, for rendering an org chart client-side")
    public ResponseEntity<ApiResponse<List<OrgChartNodeResponse>>> getOrgChart() {
        return ResponseEntity.ok(ApiResponse.success(
                hrService.getOrgChart(TenantContext.getTenantIdAsObject())));
    }

    // ── Statutory rules, medical scheme, impact report ────────────────────────
    // These use PAYROLL_* / HR_MANAGE only. The general USER_READ / USER_UPDATE authorities are not accepted anywhere in HR.

    @GetMapping("/statutory/outlook")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Whether payroll has approved tax tables for this tax year and the next. Warns from 1 February when next year's are missing")
    public ResponseEntity<ApiResponse<TaxYearOutlookResponse>> taxYearOutlook() {
        return ResponseEntity.ok(ApiResponse.success(taxYearAdminService.outlook(BusinessTime.sastToday())));
    }

    @GetMapping("/statutory/tax-years")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "Statutory tax years with their rules, source and approval state")
    public ResponseEntity<ApiResponse<List<TaxYearResponse>>> getTaxYears() {
        return ResponseEntity.ok(ApiResponse.success(statutoryRulesService.list()));
    }

    @GetMapping("/payroll/impact-report")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "Read-only comparison of recorded payslips with a recalculation under the approved rules")
    public ResponseEntity<ApiResponse<PayrollImpactResponse>> getImpactReport(
            @RequestParam(required = false) UUID runId) {
        return ResponseEntity.ok(ApiResponse.success(
                payrollImpactService.report(TenantContext.getTenantIdAsObject(), runId)));
    }

    @GetMapping("/employees/{id}/medical-scheme")
    @PreAuthorize("hasAuthority('HR_MANAGE') or T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "An employee's medical scheme membership history")
    public ResponseEntity<ApiResponse<List<MedicalSchemeResponse>>> getMedicalScheme(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                medicalSchemeService.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/employees/{id}/medical-scheme")
    @PreAuthorize("hasAuthority('HR_MANAGE') or T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Record a new stretch of medical scheme membership; the open one is closed the day before")
    public ResponseEntity<ApiResponse<MedicalSchemeResponse>> addMedicalScheme(
            @PathVariable UUID id, @Valid @RequestBody MedicalSchemeRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Membership recorded",
                medicalSchemeService.add(TenantContext.getTenantIdAsObject(), id, req, resolveUserId(principal))));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Whether the signed-in person is this employee. */
    private boolean isOwnEmployee(za.co.handyflow.platform.shared.TenantId tenantId, Principal principal, UUID employeeId) {
        UUID user = resolveUserId(principal);
        return user != null && employeeRepo.findByUserId(tenantId, user).map(e -> e.getId().equals(employeeId)).orElse(false);
    }

    private UUID resolveUserId(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); }
        catch (Exception e) { return null; }
    }
}
