package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyGovernanceService;
import za.co.handyflow.platform.property.application.internal.PropertyGovernanceService.Row;
import za.co.handyflow.platform.property.application.internal.PropertyGovernanceService.Settings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Approvals and property scope (PR-8). Reading needs PROPERTY_READ, deciding needs PROPERTY_APPROVE, settings and scope need PROPERTY_ADMIN. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property approvals and access")
public class PropertyGovernanceController {

    private final PropertyGovernanceService service;
    private final FeatureGuard featureGuard;

    public record SettingsBody(@DecimalMin("0.00") BigDecimal approveWaiverOver, @DecimalMin("0.00") BigDecimal approveRefundOver,
                               boolean approveRentChange, @Min(1) @Max(30) int retentionYears) {}
    public record DecisionBody(@Size(max = 300) String note) {}
    public record ScopeBody(List<UUID> propertyIds) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID user() { return TenantContext.getCurrentUserId(); }

    @GetMapping("/governance/settings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.settings(tenant())));
    }

    @PutMapping("/governance/settings")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> save(@Valid @RequestBody SettingsBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(tenant(),
                new Settings(b.approveWaiverOver(), b.approveRefundOver(), b.approveRentChange(), b.retentionYears()))));
    }

    @GetMapping("/approvals")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Row>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant(), status == null || status.isBlank() ? null : status.trim().toUpperCase())));
    }

    @PostMapping("/approvals/{id}/approve")
    @PreAuthorize("hasAuthority('PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<Void>> approve(@PathVariable UUID id, @Valid @RequestBody(required = false) DecisionBody b) {
        featureGuard.requireModule("property");
        service.approve(tenant(), id, user(), b == null ? null : b.note());
        return ResponseEntity.ok(ApiResponse.success("Approved and done", null));
    }

    @PostMapping("/approvals/{id}/reject")
    @PreAuthorize("hasAuthority('PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<Void>> reject(@PathVariable UUID id, @Valid @RequestBody(required = false) DecisionBody b) {
        featureGuard.requireModule("property");
        service.reject(tenant(), id, user(), b == null ? null : b.note());
        return ResponseEntity.ok(ApiResponse.success("Rejected", null));
    }

    @GetMapping("/access/users/{userId}/properties")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<UUID>>> scope(@PathVariable UUID userId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.scopeOf(tenant(), userId)));
    }

    @PutMapping("/access/users/{userId}/properties")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<UUID>>> setScope(@PathVariable UUID userId, @RequestBody ScopeBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setScope(tenant(), userId, b == null ? null : b.propertyIds())));
    }
}
