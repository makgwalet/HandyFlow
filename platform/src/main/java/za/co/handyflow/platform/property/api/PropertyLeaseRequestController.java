package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseRequestService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseRequestService.RequestRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Staff side of the tenant renewal and termination requests (PR-19). */
@RestController
@RequestMapping("/api/v1/property/lease-requests")
@RequiredArgsConstructor
@Tag(name = "Property lease requests")
public class PropertyLeaseRequestController {

    private final PropertyLeaseRequestService service;
    private final FeatureGuard featureGuard;

    public record Decision(boolean accept, String note) {}

    private static Set<String> perms() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a == null ? Set.of() : a.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<RequestRow>>> list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.staffList(TenantContext.getTenantIdAsObject(), status, leaseId)));
    }

    @PostMapping("/{id}/decision")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<RequestRow>> decide(@PathVariable UUID id, @RequestBody Decision d) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Answered", service.decide(TenantContext.getTenantIdAsObject(), id, d.accept(), d.note(), perms(), user())));
    }
}
