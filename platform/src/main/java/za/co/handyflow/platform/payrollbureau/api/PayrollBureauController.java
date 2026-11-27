package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayEmployeeChangeService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayGroupService;
import za.co.handyflow.platform.payrollbureau.dto.PayGroupDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayBankFileDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp201Dtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayPricingDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayBureauDashboardDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.*;
import za.co.handyflow.platform.payrollbureau.application.internal.PayrollBureauService;
import za.co.handyflow.platform.payrollbureau.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Foundation-layer endpoints only — practice profile and client
 * portfolio. FeatureGuard gated same as every other separately-
 * subscribable module (see billing.FeatureGuard usage elsewhere) —
 * this is an add-on module, not bundled with internal `hr`.
 */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau", description = "Multi-client payroll bureau practice management")
public class PayrollBureauController {

    private final PayrollBureauService bureauService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.PayBureauDashboardService dashboardService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.PayPricingService pricingService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.PayOperationsService operationsService;
    private final FeatureGuard featureGuard;
    private final PayEmployeeChangeService changeService;
    private final PayGroupService groupService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.PayComponentService componentService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.PayrollOutputService outputService;
    private final za.co.handyflow.platform.payrollbureau.application.internal.Emp201Service emp201Service;
    private final za.co.handyflow.platform.payrollbureau.application.internal.Emp501Service emp501Service;

    // ── Practice profile ─────────────────────────────────────────────────────

    @GetMapping("/profile")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Get the bureau's own practice profile")
    public ResponseEntity<ApiResponse<BureauProfileResponse>> getProfile() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getProfile(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Create or update the bureau's practice profile")
    public ResponseEntity<ApiResponse<BureauProfileResponse>> upsertProfile(
            @Valid @RequestBody UpdateBureauProfileRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Profile saved",
                bureauService.upsertProfile(TenantContext.getTenantIdAsObject(), req)));
    }

    // ── Client portfolio ──────────────────────────────────────────────────────

    @GetMapping("/clients")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "List active payroll clients")
    public ResponseEntity<ApiResponse<Page<PayClientResponse>>> getClients(
            @org.springframework.data.web.PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getClients(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @GetMapping("/clients/{id}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayClientResponse>> getClient(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Onboard a new payroll client")
    public ResponseEntity<ApiResponse<PayClientResponse>> createClient(
            @Valid @RequestBody CreatePayClientRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Client onboarded",
                bureauService.createClient(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/clients/{id}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayClientResponse>> updateClient(
            @PathVariable UUID id, @Valid @RequestBody CreatePayClientRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Client updated",
                bureauService.updateClient(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/clients/{id}/offboard")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayClientResponse>> offboardClient(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Client offboarded",
                bureauService.offboardClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{id}/reactivate")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayClientResponse>> reactivateClient(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Client reactivated",
                bureauService.reactivateClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @DeleteMapping("/clients/{id}")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteClient(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        bureauService.deleteClient(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Client deleted", null));
    }

    @GetMapping("/clients/{clientId}/employees")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<PayEmployeeResponse>>> getEmployees(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getEmployees(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/employees")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayEmployeeResponse>> createEmployee(
            @PathVariable UUID clientId, @Valid @RequestBody CreatePayEmployeeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Employee added",
                bureauService.createEmployee(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @GetMapping("/clients/{clientId}/pay-runs")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<Page<PayRunResponse>>> getPayRuns(
            @PathVariable UUID clientId, @PageableDefault(size = 24) Pageable pageable) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getPayRuns(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @PostMapping("/clients/{clientId}/pay-runs")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayRunResponse>> createPayRun(
            @PathVariable UUID clientId, @Valid @RequestBody CreatePayRunRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Pay run created",
                bureauService.createPayRun(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @PostMapping("/pay-runs/{payRunId}/process")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Calculate PAYE/UIF/SDL and generate payslips for every employee in this run")
    public ResponseEntity<ApiResponse<PayRunResponse>> processPayRun(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay run processed",
                bureauService.processPayRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @GetMapping("/pay-runs/{payRunId}/payslips")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<PayslipResponse>>> getPayslips(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getPayslips(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @GetMapping("/pay-runs/{payRunId}/bank-files")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    public ResponseEntity<ApiResponse<List<BankFileResponse>>> getBankFiles(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(outputService.bankFiles(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/bank-files")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Make the bank payment file (generic CSV) for a finalised pay run; a replacement needs a reason")
    public ResponseEntity<ApiResponse<BankFileResponse>> createBankFile(@PathVariable UUID payRunId,
                                                                       @RequestBody(required = false) CreateBankFileRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                outputService.createBankFile(TenantContext.getTenantIdAsObject(), payRunId, req == null ? null : req.reason())));
    }

    @GetMapping("/pay-runs/{payRunId}/bank-files/{fileId}/download")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Download a bank file; the download is recorded")
    public ResponseEntity<byte[]> downloadBankFile(@PathVariable UUID payRunId, @PathVariable UUID fileId) {
        featureGuard.requireModule("payrollbureau");
        GeneratedFile f = outputService.downloadBankFile(TenantContext.getTenantIdAsObject(), payRunId, fileId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + f.fileName() + "\"")
                .contentType(org.springframework.http.MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(f.content());
    }

    @GetMapping("/pay-runs/{payRunId}/journal")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "The payroll journal (CSV) of a finalised pay run, or its reversal if the run was reversed")
    public ResponseEntity<byte[]> downloadJournal(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        GeneratedFile f = outputService.journal(TenantContext.getTenantIdAsObject(), payRunId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + f.fileName() + "\"")
                .contentType(org.springframework.http.MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(f.content());
    }

    @GetMapping("/pay-runs/{payRunId}/review")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Checks before calculating a draft run; comparison with the previous run afterwards")
    public ResponseEntity<ApiResponse<PayRunReviewResponse>> reviewPayRun(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(bureauService.reviewPayRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/reopen")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Send a calculated or approved pay run back to draft so items can change")
    public ResponseEntity<ApiResponse<PayRunResponse>> reopenPayRun(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay run reopened",
                bureauService.reopenPayRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/approve")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Approve a calculated pay run (a different user from the one who calculated it)")
    public ResponseEntity<ApiResponse<PayRunResponse>> approvePayRun(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay run approved",
                bureauService.approvePayRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/finalise")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Finalise an approved pay run: locks it and lets payslips be sent")
    public ResponseEntity<ApiResponse<PayRunResponse>> finalisePayRun(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay run finalised",
                bureauService.finalisePayRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/reverse")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Reverse a finalised pay run, with a reason. The run and its payslips stay on record.")
    public ResponseEntity<ApiResponse<PayRunResponse>> reversePayRun(@PathVariable UUID payRunId, @RequestBody ReversePayRunRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay run reversed",
                bureauService.reversePayRun(TenantContext.getTenantIdAsObject(), payRunId, req.reason())));
    }

    @GetMapping("/pay-runs/{payRunId}/payslips/{payslipId}/lines")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "The component lines (overtime, bonus, deductions) a payslip carries")
    public ResponseEntity<ApiResponse<List<PayslipLineResponse>>> getPayslipLines(
            @PathVariable UUID payRunId, @PathVariable UUID payslipId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getPayslipLines(TenantContext.getTenantIdAsObject(), payRunId, payslipId)));
    }

    @GetMapping("/pay-components")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "The component catalogue (the standard set is made on first use)")
    public ResponseEntity<ApiResponse<List<PayComponentResponse>>> getPayComponents() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(componentService.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/pay-components")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayComponentResponse>> createPayComponent(@RequestBody CreatePayComponentRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                componentService.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PostMapping("/pay-components/{componentId}/archive")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayComponentResponse>> archivePayComponent(@PathVariable UUID componentId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(componentService.archive(TenantContext.getTenantIdAsObject(), componentId)));
    }

    @GetMapping("/clients/{clientId}/employees/{employeeId}/components")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "What the employee gets or has taken every pay period, beyond salary, travel, pension and medical")
    public ResponseEntity<ApiResponse<List<EmployeeComponentResponse>>> getEmployeeComponents(
            @PathVariable UUID clientId, @PathVariable UUID employeeId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                componentService.forEmployee(TenantContext.getTenantIdAsObject(), clientId, employeeId)));
    }

    @PutMapping("/clients/{clientId}/employees/{employeeId}/components")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Set a recurring component for an employee (amount 0 or none removes it)")
    public ResponseEntity<ApiResponse<List<EmployeeComponentResponse>>> setEmployeeComponent(
            @PathVariable UUID clientId, @PathVariable UUID employeeId, @Valid @RequestBody SetEmployeeComponentRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                componentService.setForEmployee(TenantContext.getTenantIdAsObject(), clientId, employeeId, req)));
    }

    @GetMapping("/pay-runs/{payRunId}/items")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<RunItemResponse>>> getRunItems(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(componentService.itemsOfRun(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PutMapping("/pay-runs/{payRunId}/items")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Add or change a one-off item for an employee in a draft pay run (amount 0 or none removes it)")
    public ResponseEntity<ApiResponse<List<RunItemResponse>>> setRunItem(
            @PathVariable UUID payRunId, @Valid @RequestBody SetRunItemRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(componentService.setItem(TenantContext.getTenantIdAsObject(), payRunId, req)));
    }

    @DeleteMapping("/pay-runs/{payRunId}/items/{itemId}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<RunItemResponse>>> removeRunItem(@PathVariable UUID payRunId, @PathVariable UUID itemId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(componentService.removeItem(TenantContext.getTenantIdAsObject(), payRunId, itemId)));
    }

    @GetMapping("/pay-runs/{payRunId}/payslips/{payslipId}/calculation")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "The rules, formula and inputs a payslip was calculated from")
    public ResponseEntity<ApiResponse<PayslipCalculationResponse>> getPayslipCalculation(
            @PathVariable UUID payRunId, @PathVariable UUID payslipId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getPayslipCalculation(TenantContext.getTenantIdAsObject(), payRunId, payslipId)));
    }

    @GetMapping("/pay-runs/{payRunId}/payslips/{payslipId}/pdf")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Download/print a single payslip as PDF — works regardless of whether the employee has an email on file")
    public ResponseEntity<byte[]> downloadPayslipPdf(@PathVariable UUID payRunId, @PathVariable UUID payslipId) {
        featureGuard.requireModule("payrollbureau");
        byte[] pdf = bureauService.generatePayslipPdf(TenantContext.getTenantIdAsObject(), payRunId, payslipId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"payslip.pdf\"")
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/pay-runs/{payRunId}/payslips/email")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Email payslips not yet sent (resendAll=true sends to everyone again); each result is recorded per employee")
    public ResponseEntity<ApiResponse<PayrollBureauService.PayslipDeliveryResult>> emailPayslips(@PathVariable UUID payRunId,
            @RequestParam(defaultValue = "false") boolean resendAll) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.emailPayslips(TenantContext.getTenantIdAsObject(), payRunId, resendAll, false)));
    }

    @PutMapping("/clients/{clientId}/employees/{employeeId}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayEmployeeResponse>> updateEmployee(
            @PathVariable UUID clientId, @PathVariable UUID employeeId,
            @Valid @RequestBody UpdatePayEmployeeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Employee updated",
                bureauService.updateEmployee(TenantContext.getTenantIdAsObject(), clientId, employeeId, req)));
    }

    @GetMapping("/clients/{clientId}/pay-groups")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<PayGroupResponse>>> getPayGroups(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(groupService.list(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/pay-groups")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayGroupResponse>> createPayGroup(
            @PathVariable UUID clientId, @Valid @RequestBody CreatePayGroupRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay group created",
                groupService.create(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @PostMapping("/pay-groups/{groupId}/archive")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayGroupResponse>> archivePayGroup(@PathVariable UUID groupId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pay group archived",
                groupService.archive(TenantContext.getTenantIdAsObject(), groupId)));
    }

    @GetMapping("/pay-groups/{groupId}/next-period")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "The next pay period to run for a group, with its pay date and tax year")
    public ResponseEntity<ApiResponse<NextPeriodResponse>> nextPayPeriod(@PathVariable UUID groupId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                groupService.nextPeriod(TenantContext.getTenantIdAsObject(), groupId, java.time.LocalDate.now())));
    }

    @PutMapping("/clients/{clientId}/employees/{employeeId}/pay-group")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Move an employee into a pay group, or back to the default payroll (payGroupId null)")
    public ResponseEntity<ApiResponse<Void>> assignPayGroup(@PathVariable UUID clientId, @PathVariable UUID employeeId,
                                                            @RequestBody AssignPayGroupRequest req) {
        featureGuard.requireModule("payrollbureau");
        groupService.assignEmployee(TenantContext.getTenantIdAsObject(), clientId, employeeId, req.payGroupId());
        return ResponseEntity.ok(ApiResponse.success("Pay group updated", null));
    }

    @GetMapping("/clients/{clientId}/employee-changes")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Salary and bank-detail changes for a client, newest first")
    public ResponseEntity<ApiResponse<List<PayEmployeeChangeResponse>>> getEmployeeChanges(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                changeService.list(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/employee-changes/{changeId}/approve")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Approve a held change; must be a different user from the one who asked for it")
    public ResponseEntity<ApiResponse<PayEmployeeChangeResponse>> approveEmployeeChange(
            @PathVariable UUID changeId, @Valid @RequestBody DecideChangeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Change approved", changeService.approve(
                TenantContext.getTenantIdAsObject(), changeId, TenantContext.getCurrentUserId(), req.note())));
    }

    @PostMapping("/employee-changes/{changeId}/reject")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    public ResponseEntity<ApiResponse<PayEmployeeChangeResponse>> rejectEmployeeChange(
            @PathVariable UUID changeId, @Valid @RequestBody DecideChangeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Change rejected", changeService.reject(
                TenantContext.getTenantIdAsObject(), changeId, TenantContext.getCurrentUserId(), req.note())));
    }

    @PostMapping("/employee-changes/{changeId}/cancel")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayEmployeeChangeResponse>> cancelEmployeeChange(@PathVariable UUID changeId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Change cancelled", changeService.cancel(
                TenantContext.getTenantIdAsObject(), changeId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/clients/{clientId}/deadlines/generate")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Generate EMP201/EMP501 deadlines for a client for a given year (idempotent)")
    public ResponseEntity<ApiResponse<List<PayDeadlineResponse>>> generateDeadlines(
            @PathVariable UUID clientId, @RequestParam int year) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Deadlines generated",
                bureauService.generateDeadlines(TenantContext.getTenantIdAsObject(), clientId, year)));
    }

    @GetMapping("/clients/{clientId}/deadlines")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<PayDeadlineResponse>>> getDeadlines(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getDeadlines(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/deadlines/{deadlineId}/mark-filed")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayDeadlineResponse>> markDeadlineFiled(@PathVariable UUID deadlineId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Marked filed",
                bureauService.markDeadlineFiled(TenantContext.getTenantIdAsObject(), deadlineId)));
    }

    @PostMapping(value = "/employees/{employeeId}/documents", consumes = "multipart/form-data")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayEmployeeDocumentResponse>> uploadDocument(
            @PathVariable UUID employeeId,
            @RequestParam String docType,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Document uploaded",
                bureauService.uploadDocument(TenantContext.getTenantIdAsObject(), employeeId, docType, file)));
    }

    @GetMapping("/employees/{employeeId}/documents")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<List<PayEmployeeDocumentResponse>>> getDocuments(@PathVariable UUID employeeId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getDocuments(TenantContext.getTenantIdAsObject(), employeeId)));
    }

    @GetMapping("/documents/{documentId}/download")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<byte[]> downloadDocument(@PathVariable UUID documentId) {
        featureGuard.requireModule("payrollbureau");
        var doc = bureauService.downloadDocument(TenantContext.getTenantIdAsObject(), documentId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        doc.contentType() != null ? doc.contentType() : "application/octet-stream"))
                .body(doc.content());
    }

    @PostMapping("/clients/{clientId}/fee-notes")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Generate an invoice from a processed pay run")
    public ResponseEntity<ApiResponse<PayFeeNoteResponse>> generateFeeNote(
            @PathVariable UUID clientId, @Valid @RequestBody CreatePayFeeNoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Fee note generated",
                bureauService.generateFeeNote(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @GetMapping("/clients/{clientId}/fee-notes")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<Page<PayFeeNoteResponse>>> getFeeNotes(
            @PathVariable UUID clientId, @PageableDefault(size = 24) Pageable pageable) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getFeeNotes(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @PostMapping("/fee-notes/{id}/send")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayFeeNoteResponse>> sendFeeNote(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Fee note sent",
                bureauService.sendFeeNote(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/fee-notes/{id}/payments")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayFeeNoteResponse>> recordPayment(
            @PathVariable UUID id, @Valid @RequestBody RecordPayFeeNotePaymentRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Payment recorded",
                bureauService.recordPayment(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Bureau dashboard: totals, run status, deadlines, revenue and profit by month, client table")
    public ResponseEntity<ApiResponse<Dashboard>> dashboard() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(dashboardService.dashboard(TenantContext.getTenantIdAsObject(), java.time.LocalDate.now())));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Pay runs of every client with a pay date in the period")
    public ResponseEntity<ApiResponse<List<RunRow>>> bureauRuns(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from, @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to, @RequestParam(required = false) String status) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(dashboardService.runs(TenantContext.getTenantIdAsObject(), from, to, status)));
    }

    @GetMapping("/deadlines")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Deadlines of every client due in the period")
    public ResponseEntity<ApiResponse<List<DeadlineRow>>> bureauDeadlines(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from, @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(dashboardService.deadlines(TenantContext.getTenantIdAsObject(), from, to, java.time.LocalDate.now())));
    }

    @GetMapping("/fee-notes")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Fee notes of every client invoiced in the period")
    public ResponseEntity<ApiResponse<List<FeeNoteRow>>> bureauFeeNotes(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from, @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(dashboardService.feeNotes(TenantContext.getTenantIdAsObject(), from, to, java.time.LocalDate.now())));
    }

    @PostMapping("/fee-notes/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Cancel an unpaid fee note and reverse its ledger entry")
    public ResponseEntity<ApiResponse<PayFeeNoteResponse>> cancelFeeNote(
            @PathVariable UUID id, @Valid @RequestBody CancelFeeNoteRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Fee note cancelled",
                bureauService.cancelFeeNote(TenantContext.getTenantIdAsObject(), id, req.reason())));
    }

    @GetMapping("/clients/{clientId}/pricing")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PricingResponse>> getPricing(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(pricingService.getPricing(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/clients/{clientId}/pricing")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PricingResponse>> updatePricing(
            @PathVariable UUID clientId, @Valid @RequestBody UpdatePricingRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Pricing updated", pricingService.updatePricing(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @PostMapping("/clients/{clientId}/charges")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<ChargeResponse>> addCharge(
            @PathVariable UUID clientId, @Valid @RequestBody CreateChargeRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Charge added",
                pricingService.addCharge(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @DeleteMapping("/clients/{clientId}/charges/{chargeId}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> archiveCharge(@PathVariable UUID clientId, @PathVariable UUID chargeId) {
        featureGuard.requireModule("payrollbureau");
        pricingService.archiveCharge(TenantContext.getTenantIdAsObject(), clientId, chargeId);
        return ResponseEntity.ok(ApiResponse.success("Charge removed", null));
    }

    @GetMapping("/cost-per-payslip")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<CostResponse>> getCost() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(pricingService.getCost(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/cost-per-payslip")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<CostResponse>> updateCost(@Valid @RequestBody UpdateCostRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Cost updated", pricingService.updateCost(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/profitability")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Revenue, cost and margin per client for a period")
    public ResponseEntity<ApiResponse<ProfitabilityResponse>> profitability(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(pricingService.profitability(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @PostMapping("/clients/{id}/portal-invites")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Payroll Bureau Client Portal")
    @Operation(summary = "Invite a client contact to the payroll bureau portal")
    public ResponseEntity<ApiResponse<PortalAccessGrantResponse>> invitePortalUser(
            @PathVariable UUID id, @Valid @RequestBody InvitePortalUserRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invite sent",
                bureauService.invitePortalUser(TenantContext.getTenantIdAsObject(), id,
                        req.email(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/clients/{id}/portal-invites")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Payroll Bureau Client Portal")
    @Operation(summary = "List portal access grants for a client")
    public ResponseEntity<ApiResponse<List<PortalAccessGrantResponse>>> getPortalAccessGrants(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                bureauService.getPortalAccessGrants(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{clientId}/portal-invites/{grantId}/revoke")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Payroll Bureau Client Portal")
    @Operation(summary = "Revoke a client's portal access")
    public ResponseEntity<ApiResponse<PortalAccessGrantResponse>> revokePortalAccess(
            @PathVariable UUID clientId, @PathVariable UUID grantId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Portal access revoked",
                bureauService.revokePortalAccess(TenantContext.getTenantIdAsObject(), clientId, grantId,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping(value = "/clients/{clientId}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<PayClientResponse>> attachLogo(
            @PathVariable UUID clientId, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Logo uploaded",
                bureauService.attachLogo(TenantContext.getTenantIdAsObject(), clientId, file,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/clients/{clientId}/logo")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<byte[]> downloadLogo(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        var logo = bureauService.downloadLogo(TenantContext.getTenantIdAsObject(), clientId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(logo.contentType())).body(logo.content());
    }

    @PostMapping(value = "/profile/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<BureauProfileResponse>> attachProfileLogo(@RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success("Logo uploaded",
                bureauService.attachProfileLogo(TenantContext.getTenantIdAsObject(), file,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/profile/logo")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<byte[]> downloadProfileLogo() {
        featureGuard.requireModule("payrollbureau");
        var logo = bureauService.downloadProfileLogo(TenantContext.getTenantIdAsObject());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(logo.contentType())).body(logo.content());
    }


    // ── SARS: EMP201 monthly figures and ETI (phase 4) ──────────────────────────────

    @GetMapping("/clients/{clientId}/emp201")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "EMP201 returns for a tax year (March to February), given as the year it ends in")
    public ResponseEntity<ApiResponse<List<Emp201Response>>> listEmp201(@PathVariable UUID clientId, @RequestParam int taxYear) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(emp201Service.list(TenantContext.getTenantIdAsObject(), clientId, taxYear)));
    }

    @GetMapping("/clients/{clientId}/emp201/{month}")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    public ResponseEntity<ApiResponse<Emp201Response>> getEmp201(@PathVariable UUID clientId, @PathVariable String month) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                emp201Service.get(TenantContext.getTenantIdAsObject(), clientId, java.time.YearMonth.parse(month))));
    }

    @PostMapping("/clients/{clientId}/emp201/{month}/prepare")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Work out (or re-work) the EMP201 figures and ETI for a month from the finalised runs paid in it")
    public ResponseEntity<ApiResponse<Emp201Response>> prepareEmp201(@PathVariable UUID clientId, @PathVariable String month) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(
                emp201Service.prepare(TenantContext.getTenantIdAsObject(), clientId, java.time.YearMonth.parse(month))));
    }

    @PostMapping("/clients/{clientId}/emp201/{month}/file")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Record that the EMP201 was filed on SARS eFiling, with the reference. The figures are then fixed.")
    public ResponseEntity<ApiResponse<Emp201Response>> fileEmp201(@PathVariable UUID clientId, @PathVariable String month,
                                                                 @RequestBody(required = false) FileEmp201Request req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(emp201Service.markFiled(TenantContext.getTenantIdAsObject(), clientId,
                java.time.YearMonth.parse(month), req == null ? null : req.reference())));
    }

    @PutMapping("/clients/{clientId}/eti-claim")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Mark whether this client is allowed to claim ETI (their SARS returns and debt are in order)")
    public ResponseEntity<ApiResponse<Void>> setEtiClaim(@PathVariable UUID clientId, @RequestBody EtiClaimRequest req) {
        featureGuard.requireModule("payrollbureau");
        emp201Service.setClientEtiClaim(TenantContext.getTenantIdAsObject(), clientId, req.claimable(), req.note());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PutMapping("/clients/{clientId}/employees/{employeeId}/eti")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "Set the facts ETI needs about an employee")
    public ResponseEntity<ApiResponse<Void>> setEmployeeEti(@PathVariable UUID clientId, @PathVariable UUID employeeId,
                                                           @RequestBody EmployeeEtiRequest req) {
        featureGuard.requireModule("payrollbureau");
        emp201Service.setEmployeeEti(TenantContext.getTenantIdAsObject(), clientId, employeeId, req);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/clients/{clientId}/emp501")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')")
    @Operation(summary = "EMP501 reconciliation and tax-certificate figures for INTERIM (March to August) or ANNUAL (March to February), by the year the tax year ends in")
    public ResponseEntity<ApiResponse<Emp501Response>> emp501(@PathVariable UUID clientId, @RequestParam String period, @RequestParam int taxYear) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(emp501Service.build(TenantContext.getTenantIdAsObject(), clientId, period.toUpperCase(), taxYear)));
    }

    @GetMapping("/clients/{clientId}/emp501/working-paper")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "CSV working paper of the tax-certificate figures (for review; not the SARS submission file)")
    public ResponseEntity<byte[]> emp501WorkingPaper(@PathVariable UUID clientId, @RequestParam String period, @RequestParam int taxYear) {
        featureGuard.requireModule("payrollbureau");
        GeneratedFile f = emp501Service.workingPaper(TenantContext.getTenantIdAsObject(), clientId, period.toUpperCase(), taxYear);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + f.fileName() + "\"")
                .contentType(org.springframework.http.MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(f.content());
    }

    @PostMapping("/pay-runs/{payRunId}/send-to-client")
    @PreAuthorize("hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN','PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Send a bureau-approved pay run to the client for their approval")
    public ResponseEntity<ApiResponse<PayRunResponse>> sendToClient(@PathVariable UUID payRunId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(bureauService.sendToClient(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PutMapping("/clients/{clientId}/client-approval")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Switch on or off the client's own approval of its pay runs")
    public ResponseEntity<ApiResponse<PayClientResponse>> setClientApproval(@PathVariable UUID clientId, @RequestBody ClientApprovalRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(bureauService.setClientApprovalRequired(TenantContext.getTenantIdAsObject(), clientId, req.required())));
    }

    public record ClientApprovalRequest(boolean required) {}

    public record PayeMethodRequest(String method) {}

    @PutMapping("/clients/{clientId}/paye-method")
    @PreAuthorize("hasAuthority('PAYROLLBUREAU_APPROVE')")
    @Operation(summary = "Choose how PAYE on regular pay is worked out for the client: PERIODIC or year-to-date AVERAGING")
    public ResponseEntity<ApiResponse<PayClientResponse>> setPayeMethod(@PathVariable UUID clientId, @RequestBody PayeMethodRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(bureauService.setPayeMethod(TenantContext.getTenantIdAsObject(), clientId, req == null ? null : req.method())));
    }

    // ── Operations: staff, assignment, service levels, onboarding, workload ───

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    @GetMapping("/staff")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Active users of the bureau who can be assigned as consultant or reviewer")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.Staff>>> staff() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.staff(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/clients/{id}/service")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Consultant, reviewer, service package and SLA cut-offs for a client")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ServiceTerms>> service(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.service(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/clients/{id}/assignment")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Assign the consultant and the reviewer (they must be different people)")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ServiceTerms>> assign(
            @PathVariable UUID id, @RequestBody za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.AssignmentRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.assign(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PutMapping("/clients/{id}/sla")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Set the service package and the SLA cut-off days before pay date")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ServiceTerms>> setSla(
            @PathVariable UUID id, @jakarta.validation.Valid @RequestBody za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.SlaRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.setSla(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/clients/{id}/sla")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "SLA status of this client's open and recent runs")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ClientSla>> clientSla(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.clientSla(TenantContext.getTenantIdAsObject(), id, java.time.LocalDate.now())));
    }

    @GetMapping("/clients/{id}/onboarding")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Onboarding checklist, worked out from the client's data")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.Onboarding>> onboarding(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.onboarding(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{id}/activate")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Finish onboarding. Incomplete onboarding needs an acknowledgement and an administrator")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.Onboarding>> activate(
            @PathVariable UUID id, @jakarta.validation.Valid @RequestBody za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ActivateRequest req) {
        featureGuard.requireModule("payrollbureau");
        boolean admin = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().stream().anyMatch(a -> "PAYROLLBUREAU_ADMIN".equals(a.getAuthority()));
        return ResponseEntity.ok(ApiResponse.success(operationsService.activate(
                TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), admin, req)));
    }

    @GetMapping("/workload")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Workload per consultant and the SLA breaches behind it")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.Workload>> workload() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(operationsService.workload(TenantContext.getTenantIdAsObject(), java.time.LocalDate.now())));
    }
}
