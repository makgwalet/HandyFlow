package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAssuranceService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAssuranceService.Map_;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/assurance")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Combined assurance", description = "Who gives assurance over each audit area, across the lines")
public class AuditAssuranceController {
    private final AuditAssuranceService service;
    private final FeatureGuard featureGuard;

    public record ProviderRequest(UUID universeEntryId, String line, String provider, String activity, LocalDate lastDone, Integer everyMonths, String note) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }
    private ResponseEntity<ApiResponse<Map_>> ok(Map_ m) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(m)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Each audit area with who gives assurance over it, and what to look at. It does not judge the assurance.")
    public ResponseEntity<ApiResponse<Map_>> map() { return ok(service.map(tenant(), today())); }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    @Operation(summary = "List a provider of assurance over an area")
    public ResponseEntity<ApiResponse<Map_>> add(@RequestBody ProviderRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.add(tenant(), r.universeEntryId(), r.line(), r.provider(), r.activity(), r.lastDone(), r.everyMonths(), r.note(), TenantContext.getCurrentUserId(), today()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    public ResponseEntity<ApiResponse<Map_>> update(@PathVariable UUID id, @RequestBody ProviderRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.update(tenant(), id, r.line(), r.provider(), r.activity(), r.lastDone(), r.everyMonths(), r.note(), today()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_UNIVERSE_MANAGE')")
    public ResponseEntity<ApiResponse<Map_>> remove(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ok(service.remove(tenant(), id, today()));
    }
}
