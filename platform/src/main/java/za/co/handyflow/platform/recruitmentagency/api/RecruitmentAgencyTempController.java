package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyTempReportService;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyTempService;
import za.co.handyflow.platform.recruitmentagency.dto.TempReportDtos.TempInvoiceRow;
import za.co.handyflow.platform.recruitmentagency.dto.AgencyInvoiceResponse;
import za.co.handyflow.platform.recruitmentagency.dto.TempDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Temp staffing: assignments, weekly timesheets, approval. Capturing needs placement rights; approving needs billing rights. */
@RestController
@RequestMapping("/api/v1/recruitment-agency/temp")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency temp staffing", description = "Temp assignments and weekly timesheets")
public class RecruitmentAgencyTempController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";
    private static final String CAPTURE = "hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')";
    private static final String APPROVE = "hasAnyAuthority('RECRUITMENTAGENCY_BILLING_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyTempService service;
    private final RecruitmentAgencyTempReportService reports;
    private final FeatureGuard featureGuard;

    @GetMapping("/assignments")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<AssignmentResponse>>> list(@RequestParam(defaultValue = "") String status) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/assignments")
    @PreAuthorize(CAPTURE)
    @Operation(summary = "Put a candidate on a temp assignment at an hourly pay and bill rate")
    public ResponseEntity<ApiResponse<AssignmentResponse>> create(@RequestBody AssignmentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Assignment created",
                service.create(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserName())));
    }

    @PutMapping("/assignments/{id}")
    @PreAuthorize(CAPTURE)
    public ResponseEntity<ApiResponse<AssignmentResponse>> update(@PathVariable UUID id, @RequestBody AssignmentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/assignments/{id}/end")
    @PreAuthorize(CAPTURE)
    public ResponseEntity<ApiResponse<AssignmentResponse>> end(@PathVariable UUID id, @RequestBody(required = false) EndAssignmentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.end(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.endDate())));
    }

    @GetMapping("/assignments/{id}/timesheets")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<TimesheetResponse>>> timesheets(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.timesheetsFor(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/assignments/{id}/timesheets/{weekStart}")
    @PreAuthorize(CAPTURE)
    @Operation(summary = "Save the hours for one week (weekStart is the Monday)")
    public ResponseEntity<ApiResponse<TimesheetResponse>> saveHours(@PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart, @RequestBody TimesheetRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.saveHours(TenantContext.getTenantIdAsObject(), id, weekStart, req)));
    }

    @PostMapping("/assignments/{id}/timesheets/{weekStart}/submit")
    @PreAuthorize(CAPTURE)
    public ResponseEntity<ApiResponse<TimesheetResponse>> submit(@PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Submitted for approval", service.submit(TenantContext.getTenantIdAsObject(), id, weekStart)));
    }

    @PostMapping("/assignments/{id}/timesheets/{weekStart}/approve")
    @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<TimesheetResponse>> approve(@PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Approved",
                service.approve(TenantContext.getTenantIdAsObject(), id, weekStart, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/assignments/{id}/timesheets/{weekStart}/reject")
    @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<TimesheetResponse>> reject(@PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart, @RequestBody RejectRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Sent back",
                service.reject(TenantContext.getTenantIdAsObject(), id, weekStart, req == null ? null : req.reason(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/clients/{clientId}/invoice")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Invoice all of a client's approved, not-yet-invoiced temp weeks in one invoice")
    public ResponseEntity<ApiResponse<AgencyInvoiceResponse>> invoice(@PathVariable UUID clientId, @RequestBody InvoiceTempRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED).body(ApiResponse.success("Invoice generated",
                service.invoiceClient(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @GetMapping("/timesheets/pending")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<PendingTimesheet>>> pending() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/billable")
    @PreAuthorize(READ)
    @Operation(summary = "Approved hours per client: what can be billed and what is owed to temps")
    public ResponseEntity<ApiResponse<List<ClientBillable>>> billable() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.billable(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/invoices")
    @PreAuthorize(READ)
    @Operation(summary = "Temp staffing invoices, with the weeks on each")
    public ResponseEntity<ApiResponse<List<TempInvoiceRow>>> tempInvoices() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(reports.tempInvoices(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/invoices/{invoiceId}/schedule")
    @PreAuthorize(READ)
    @Operation(summary = "The timesheet schedule behind a temp invoice, as a PDF to send with it")
    public ResponseEntity<byte[]> schedule(@PathVariable UUID invoiceId) {
        featureGuard.requireModule("recruitmentagency");
        byte[] pdf = reports.schedulePdf(TenantContext.getTenantIdAsObject(), invoiceId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"timesheet-schedule.pdf\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Type", "application/pdf")
                .body(pdf);
    }

    /** Pay figures for approved weeks: needs the same billing right as approving them. */
    @GetMapping("/payroll-export")
    @PreAuthorize(APPROVE)
    @Operation(summary = "CSV of approved weeks that start between two dates, with hours and gross pay, for payroll")
    public ResponseEntity<byte[]> payrollExport(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("recruitmentagency");
        String csv = reports.payrollCsv(TenantContext.getTenantIdAsObject(), from, to);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"temp-payroll-" + from + "-to-" + to + ".csv\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Type", "text/csv; charset=UTF-8")
                .body(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
