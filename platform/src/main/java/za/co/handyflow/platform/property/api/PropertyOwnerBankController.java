package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyAccessCheckService;
import za.co.handyflow.platform.property.application.internal.PropertyAccessCheckService.Finding;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBankService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBankService.Row;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Owner bank detail approvals and the access conflict report (PR-26). */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property owner bank control")
public class PropertyOwnerBankController {

    private final PropertyOwnerBankService bank;
    private final PropertyAccessCheckService access;
    private final FeatureGuard featureGuard;

    public record DecisionRequest(boolean approve, String note) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/owner-bank")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Row>>> status() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(bank.status(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/owner-bank/{changeId}/decision")
    @PreAuthorize("hasAnyAuthority('PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Row>>> decide(@PathVariable UUID changeId, @RequestBody DecisionRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(bank.decide(TenantContext.getTenantIdAsObject(), changeId, req.approve(), req.note(), user())));
    }

    @GetMapping("/access-check")
    @PreAuthorize("hasAnyAuthority('PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<List<Finding>>> accessCheck() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(access.findings(TenantContext.getTenantIdAsObject())));
    }
}
