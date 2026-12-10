package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.InspectionService;
import za.co.handyflow.platform.auditpractice.application.internal.InspectionService.Overview;
import za.co.handyflow.platform.auditpractice.application.internal.InspectionService.Trends;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** A read-only summary of what the firm has recorded, for an inspector or partner. */
@RestController("auditPracticeInspectionController")
@RequestMapping("/api/v1/audit-practice/inspection")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Inspection summary")
public class InspectionController {

    private final InspectionService service;
    private final FeatureGuard featureGuard;

    @GetMapping @PreAuthorize("hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')")
    public ResponseEntity<ApiResponse<Overview>> overview() {
        featureGuard.requireModule("externalaudit");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/trends") @PreAuthorize("hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')")
    public ResponseEntity<ApiResponse<Trends>> trends(@RequestParam(required = false) Integer months) {
        featureGuard.requireModule("externalaudit");
        return ResponseEntity.ok(ApiResponse.success(service.trends(TenantContext.getTenantIdAsObject(), months)));
    }
}
