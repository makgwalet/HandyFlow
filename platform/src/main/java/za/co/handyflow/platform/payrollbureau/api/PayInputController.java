package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayEmployeeImportService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayInputService;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.payrollbureau.dto.PayInputDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bureau side of client input collection: open a period, then accept or reject what the client sent. */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Client Inputs", description = "Per-period inputs from the client")
public class PayInputController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayInputService inputService;
    private final PayEmployeeImportService importService;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/input-periods")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "A client's input periods, newest first")
    public ResponseEntity<ApiResponse<List<Period>>> periods(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.forClient(TenantContext.getTenantIdAsObject(), clientId, LocalDate.now())));
    }

    @PostMapping("/clients/{clientId}/input-periods")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Open an input period for the client; the cut-off comes from the client's inputs SLA")
    public ResponseEntity<ApiResponse<Period>> open(@PathVariable UUID clientId, @RequestBody OpenPeriodRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.open(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }

    @GetMapping("/input-periods/{periodId}")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "One input period with its lines")
    public ResponseEntity<ApiResponse<PeriodDetail>> detail(@PathVariable UUID periodId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.detail(TenantContext.getTenantIdAsObject(), periodId, LocalDate.now())));
    }

    @PostMapping("/input-lines/{lineId}/accept")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Accept a line and apply it (pay item, new employee, leaver, or a change held for approval)")
    public ResponseEntity<ApiResponse<PeriodDetail>> accept(@PathVariable UUID lineId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.accept(TenantContext.getTenantIdAsObject(), lineId, TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PostMapping("/input-lines/{lineId}/reject")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Reject a line with a reason the client can read")
    public ResponseEntity<ApiResponse<PeriodDetail>> reject(@PathVariable UUID lineId, @RequestBody RejectRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.reject(TenantContext.getTenantIdAsObject(), lineId, TenantContext.getCurrentUserId(),
                req == null ? null : req.reason(), LocalDate.now())));
    }

    @PostMapping("/input-periods/{periodId}/reopen")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Let the client edit and submit again")
    public ResponseEntity<ApiResponse<PeriodDetail>> reopen(@PathVariable UUID periodId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.reopen(TenantContext.getTenantIdAsObject(), periodId, LocalDate.now())));
    }

    @PostMapping("/input-periods/{periodId}/close")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Close the period: the client can no longer change it")
    public ResponseEntity<ApiResponse<PeriodDetail>> close(@PathVariable UUID periodId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.close(TenantContext.getTenantIdAsObject(), periodId, LocalDate.now())));
    }

    @PutMapping("/input-periods/{periodId}/cutoff")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Move the cut-off date for this period")
    public ResponseEntity<ApiResponse<PeriodDetail>> extend(@PathVariable UUID periodId, @RequestBody ExtendRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.extend(TenantContext.getTenantIdAsObject(), periodId,
                req == null ? null : req.cutoffDate(), LocalDate.now())));
    }

    @GetMapping("/inputs/queue")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Submitted input periods waiting for the bureau, oldest first")
    public ResponseEntity<ApiResponse<List<QueueRow>>> queue() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(inputService.queue(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping(value = "/clients/{clientId}/import/employees", consumes = "multipart/form-data")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Check an employee file (commit=false) or import its valid rows (commit=true). Existing ID numbers are skipped")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.payrollbureau.dto.PayImportDtos.Preview>> importEmployees(
            @PathVariable UUID clientId, @RequestParam("file") MultipartFile file, @RequestParam(value = "commit", defaultValue = "false") boolean commit) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(importService.run(TenantContext.getTenantIdAsObject(), clientId, file, commit)));
    }
}
