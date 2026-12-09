package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyCollectorLinkService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/collections-agency/collectors")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Collector link")
public class CollAgencyCollectorLinkController {

    private final CollAgencyCollectorLinkService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/{id}/link-me")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Link this collector profile to the signed-in user (one profile per user), so My work shows their accounts")
    public ResponseEntity<ApiResponse<Void>> linkMe(@PathVariable UUID id) {
        featureGuard.requireModule("collectionsagency");
        service.linkToUser(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Linked", null));
    }

    @PostMapping("/{id}/unlink")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Remove the user link from this collector profile")
    public ResponseEntity<ApiResponse<Void>> unlink(@PathVariable UUID id) {
        featureGuard.requireModule("collectionsagency");
        service.unlink(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Unlinked", null));
    }
}
