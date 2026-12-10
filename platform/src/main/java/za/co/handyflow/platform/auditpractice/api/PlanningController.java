package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.PlanningService;
import za.co.handyflow.platform.auditpractice.application.internal.PlanningService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Materiality and the risk register of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Planning")
public class PlanningController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final PlanningService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/materiality") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Materiality>>> materiality(@PathVariable UUID id) { return ok(service.materiality(tenant(), id)); }

    @PostMapping("/materiality") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Materiality>>> setMateriality(@PathVariable UUID id, @RequestBody NewMateriality n) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Materiality recorded", service.setMateriality(tenant(), id, n, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/materiality/{versionId}/approve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Materiality>>> approve(@PathVariable UUID id, @PathVariable UUID versionId) { return ok(service.approveMateriality(tenant(), id, versionId, TenantContext.getCurrentUserId())); }

    @GetMapping("/risks") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Risk>>> risks(@PathVariable UUID id) { return ok(service.risks(tenant(), id)); }

    @PostMapping("/risks") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Risk>>> addRisk(@PathVariable UUID id, @RequestBody RiskBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Risk added", service.addRisk(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/risks/{riskId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Risk>>> changeRisk(@PathVariable UUID id, @PathVariable UUID riskId, @RequestBody RiskBody b) { return ok(service.changeRisk(tenant(), id, riskId, b, TenantContext.getCurrentUserId())); }

    @DeleteMapping("/risks/{riskId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Risk>>> removeRisk(@PathVariable UUID id, @PathVariable UUID riskId) { return ok(service.removeRisk(tenant(), id, riskId, TenantContext.getCurrentUserId())); }

    @GetMapping("/risks/history") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<RiskEvent>>> history(@PathVariable UUID id) { return ok(service.riskHistory(tenant(), id)); }
}
