package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBackfillService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBackfillService.Check;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBackfillService.Item;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerBackfillService.Run;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Back-filling owner statement journals, with a dry run first (PR-23), and the owner statement check. */
@RestController
@RequestMapping("/api/v1/property/owner-gl/backfill")
@RequiredArgsConstructor
@Tag(name = "Property owner statement back-fill")
public class PropertyOwnerBackfillController {

    private final PropertyOwnerBackfillService service;
    private final FeatureGuard featureGuard;

    public record ConfirmRequest(LocalDate from, LocalDate to, String note) {}
    public record ExecuteRequest(UUID bankAccountId) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static boolean admin() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch("PROPERTY_ADMIN"::equals);
    }

    @GetMapping("/check")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<Check>> check() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.check(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<List<Run>>> runs() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/runs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> dryRun() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.dryRun(TenantContext.getTenantIdAsObject(), user())));
    }

    @GetMapping("/runs/{id}/items")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<List<Item>>> items(@PathVariable UUID id, @RequestParam(defaultValue = "500") int limit) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.items(TenantContext.getTenantIdAsObject(), id, limit)));
    }

    @PostMapping("/runs/{id}/confirm")
    @PreAuthorize("hasAnyAuthority('PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> confirm(@PathVariable UUID id, @RequestBody ConfirmRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.confirm(TenantContext.getTenantIdAsObject(), id, req.from(), req.to(), req.note(), user(), admin())));
    }

    @PostMapping("/runs/{id}/execute")
    @PreAuthorize("hasAnyAuthority('PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Run>> execute(@PathVariable UUID id, @RequestBody(required = false) ExecuteRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Done", service.execute(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.bankAccountId(), user())));
    }
}
