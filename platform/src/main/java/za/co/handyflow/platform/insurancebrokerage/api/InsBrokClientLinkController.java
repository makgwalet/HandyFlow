package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClientLinkService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClientLinkService.Issued;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClientLinkService.LinkRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Staff side of a client's private link: make one (the secret is shown once), list them, switch one off. Limited to clients the caller may see. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
@Tag(name = "Insurance Brokerage - Client links")
public class InsBrokClientLinkController {

    public record CreateRequest(String label, Integer days, Boolean showFees) {}

    private final InsBrokClientLinkService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/portal-links")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "A client's private links, newest first (the secret is never returned)")
    public ResponseEntity<ApiResponse<List<LinkRow>>> list(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/portal-links")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Makes a read-only private link for a client, valid 7, 30 or 90 days. The address is in the answer once and is never stored")
    public ResponseEntity<ApiResponse<Issued>> create(@PathVariable UUID clientId, @RequestBody CreateRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success("Link made", service.create(TenantContext.getTenantIdAsObject(), clientId, req.label(), req.days(), Boolean.TRUE.equals(req.showFees()))));
    }

    @PostMapping("/portal-links/{id}/revoke")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Switches a private link off")
    public ResponseEntity<ApiResponse<LinkRow>> revoke(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Link switched off", service.revoke(TenantContext.getTenantIdAsObject(), id)));
    }
}
