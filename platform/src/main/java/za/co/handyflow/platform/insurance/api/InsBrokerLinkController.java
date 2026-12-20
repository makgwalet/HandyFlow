package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsBrokerLinkService;
import za.co.handyflow.platform.insurance.application.internal.InsBrokerLinkService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Administrators issue and switch off a broker's private links. */
@RestController
@RequestMapping("/api/v1/insurance/broker-links")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Broker private links")
public class InsBrokerLinkController {

    private final InsBrokerLinkService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<List<LinkRow>>> list() {
        featureGuard.requireModule("insurance");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<Issued>> create(@RequestBody LinkRequest req) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Link created", service.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PostMapping("/{id}/revoke")
    @PreAuthorize(InsPermissions.SETTINGS)
    public ResponseEntity<ApiResponse<LinkRow>> revoke(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.ok(ApiResponse.success(service.revoke(TenantContext.getTenantIdAsObject(), id)));
    }
}
