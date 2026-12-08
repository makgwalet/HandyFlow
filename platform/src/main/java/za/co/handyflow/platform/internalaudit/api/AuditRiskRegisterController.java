package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditRiskRegisterService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditRiskRegisterService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Risk register and controls", description = "Risks, the control library, and which controls cover which risks")
public class AuditRiskRegisterController {
    private final AuditRiskRegisterService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/risks")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Risk register, highest inherent score first; optional filter by audit area")
    public ResponseEntity<ApiResponse<List<RiskView>>> risks(@RequestParam(required = false) UUID universeEntryId) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.risks(TenantContext.getTenantIdAsObject(), universeEntryId)));
    }

    @PostMapping("/risks")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<RiskView>> createRisk(@RequestBody RiskRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                service.createRisk(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/risks/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<RiskView>> updateRisk(@PathVariable UUID id, @RequestBody RiskRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.updateRisk(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/controls/{id}/tests")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Test history of a control, newest first")
    public ResponseEntity<ApiResponse<List<ControlTest>>> controlTests(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.tests(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/controls/{id}/tests")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    @Operation(summary = "Record a test of a control (append-only)")
    public ResponseEntity<ApiResponse<ControlTest>> recordControlTest(@PathVariable UUID id, @RequestBody ControlTestRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                service.recordTest(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), id, req)));
    }

    @GetMapping("/controls")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Control library")
    public ResponseEntity<ApiResponse<List<ControlView>>> controls() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.controls(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/controls")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<ControlView>> createControl(@RequestBody ControlRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                service.createControl(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/controls/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<ControlView>> updateControl(@PathVariable UUID id, @RequestBody ControlRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.updateControl(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PutMapping("/risks/{riskId}/controls/{controlId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    @Operation(summary = "Link a control to a risk (or change how fully it covers it)")
    public ResponseEntity<ApiResponse<RiskView>> link(@PathVariable UUID riskId, @PathVariable UUID controlId,
                                                      @RequestBody(required = false) Map<String, String> body) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.link(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(),
                riskId, controlId, body == null ? null : body.get("coverage"))));
    }

    @DeleteMapping("/risks/{riskId}/controls/{controlId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE')")
    public ResponseEntity<ApiResponse<RiskView>> unlink(@PathVariable UUID riskId, @PathVariable UUID controlId) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.unlink(TenantContext.getTenantIdAsObject(), riskId, controlId)));
    }
}
