package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyEscalationService;
import za.co.handyflow.platform.property.application.internal.PropertyEscalationService.CpiRow;
import za.co.handyflow.platform.property.application.internal.PropertyEscalationService.Plan;
import za.co.handyflow.platform.property.application.internal.PropertyEscalationService.PlanRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Fixed, stepped and CPI escalation plans, and CPI figures (PR-24). */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property escalation plans")
public class PropertyEscalationController {

    private final PropertyEscalationService service;
    private final FeatureGuard featureGuard;

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/leases/{id}/escalation-plan")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Plan>> plan(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.plan(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/leases/{id}/escalation-plan")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Plan>> save(@PathVariable UUID id, @RequestBody PlanRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/cpi-rates")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<CpiRow>>> cpi() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.cpi(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/cpi-rates")
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<CpiRow>>> saveCpi(@RequestBody CpiRow req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.saveCpi(TenantContext.getTenantIdAsObject(), req, user())));
    }
}
