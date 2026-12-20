package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyGlAuditService;
import za.co.handyflow.platform.property.application.internal.PropertyGlAuditService.Item;
import za.co.handyflow.platform.property.application.internal.PropertyGlAuditService.Run;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The Property GL audit: a dry run that compares Property's ledger with Accounting's journals. It changes nothing (PR-17). */
@RestController
@RequestMapping("/api/v1/property/gl-audit")
@RequiredArgsConstructor
@Tag(name = "Property GL audit")
public class PropertyGlAuditController {

    private final PropertyGlAuditService service;
    private final FeatureGuard featureGuard;

    public record ConfirmRequest(LocalDate from, LocalDate to, String note) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static boolean admin() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch("PROPERTY_ADMIN"::equals);
    }

    @PostMapping("/runs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    @Operation(summary = "Run the audit (dry run). Nothing is posted or changed.")
    public ResponseEntity<ApiResponse<Run>> run() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.dryRun(TenantContext.getTenantIdAsObject(), user())));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<List<Run>>> list() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/runs/{id}/items")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<ApiResponse<List<Item>>> items(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.items(TenantContext.getTenantIdAsObject(), id, 500)));
    }

    @GetMapping(value = "/runs/{id}/csv", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN','PROPERTY_APPROVE')")
    public ResponseEntity<byte[]> csv(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        byte[] body = service.csv(TenantContext.getTenantIdAsObject(), id).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"gl-audit.csv\"").contentType(MediaType.parseMediaType("text/csv")).body(body);
    }

    @PostMapping("/runs/{id}/confirm")
    @PreAuthorize("hasAnyAuthority('PROPERTY_APPROVE','PROPERTY_ADMIN')")
    @Operation(summary = "A reviewer confirms the date range after reading the report. Still nothing is re-posted.")
    public ResponseEntity<ApiResponse<Run>> confirm(@PathVariable UUID id, @RequestBody ConfirmRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.confirm(TenantContext.getTenantIdAsObject(), id, req.from(), req.to(), req.note(), user(), admin())));
    }
}
