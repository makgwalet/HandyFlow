package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateRules.Mandate;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateService.MandateView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** A creditor client's mandate: dates, settlement limits and scope. */
@RestController
@RequestMapping("/api/v1/collections-agency/clients/{clientId}/mandate")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Mandate")
public class CollAgencyMandateController {

    private final CollAgencyMandateService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "The client's current mandate with its status (NOT_STARTED, ACTIVE, EXPIRING_SOON, EXPIRED). Null when none is recorded")
    public ResponseEntity<ApiResponse<MandateView>> current(@PathVariable UUID clientId) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.current(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Record a new mandate. The previous one is ended, not edited. Limits apply only when enforced is true")
    public ResponseEntity<ApiResponse<MandateView>> replace(@PathVariable UUID clientId, @RequestBody Mandate body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Mandate saved",
                service.replace(TenantContext.getTenantIdAsObject(), clientId, body, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<MandateView>>> history(@PathVariable UUID clientId) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.history(TenantContext.getTenantIdAsObject(), clientId)));
    }
}
