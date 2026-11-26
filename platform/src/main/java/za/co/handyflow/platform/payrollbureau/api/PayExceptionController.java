package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayExceptionService;
import za.co.handyflow.platform.payrollbureau.dto.PayExceptionDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Exceptions found by the run checks, across all open runs. */
@RestController
@RequestMapping("/api/v1/payroll-bureau")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Exceptions", description = "Run-check findings to investigate and explain")
public class PayExceptionController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayExceptionService exceptionService;
    private final FeatureGuard featureGuard;

    @GetMapping("/exceptions")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Exceptions on every open run, refreshed from the run checks")
    public ResponseEntity<ApiResponse<Workspace>> workspace() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(exceptionService.workspace(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/pay-runs/{runId}/exceptions")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "One run's exceptions, with the reasons given for explained ones")
    public ResponseEntity<ApiResponse<List<Item>>> forRun(@PathVariable UUID runId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(exceptionService.forRun(TenantContext.getTenantIdAsObject(), runId)));
    }

    @PostMapping("/exceptions/{id}/explain")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Explain a warning; the reason shows to the reviewer. Blocking problems cannot be explained.")
    public ResponseEntity<ApiResponse<Item>> explain(@PathVariable UUID id, @Valid @RequestBody ExplainRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(exceptionService.explain(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req.note())));
    }

    @PostMapping("/exceptions/{id}/reopen")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Withdraw an explanation")
    public ResponseEntity<ApiResponse<Item>> reopen(@PathVariable UUID id) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(exceptionService.withdraw(TenantContext.getTenantIdAsObject(), id)));
    }
}
