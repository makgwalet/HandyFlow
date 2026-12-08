package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditTimeService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditTimeService.Worked;
import za.co.handyflow.platform.internalaudit.application.internal.AuditTimeService.YearView;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/time")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Time log", description = "Time spent on engagements, and planned days against days worked")
public class AuditTimeController {
    private final AuditTimeService service;
    private final EngagementAccess access;
    private final FeatureGuard featureGuard;

    public record LogRequest(LocalDate workDate, BigDecimal hours, String note) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }

    @GetMapping("/engagements/{id}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Time logged on an engagement; engagement scoping applies")
    public ResponseEntity<ApiResponse<Worked>> forEngagement(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(service.forEngagement(tenant(), id)));
    }

    @PostMapping("/engagements/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    @Operation(summary = "Log your own time on an engagement (quarter-hour steps, not in the future, not more than 90 days back, not on a closed engagement)")
    public ResponseEntity<ApiResponse<Worked>> log(@PathVariable UUID id, @RequestBody LogRequest req) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(service.log(tenant(), id, req.workDate(), req.hours(), req.note(), me(), today())));
    }

    @DeleteMapping("/engagements/{id}/entries/{entryId}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_WORKPAPER_MANAGE')")
    @Operation(summary = "Remove your own time entry while it is inside the 90 day window and the engagement is open")
    public ResponseEntity<ApiResponse<Worked>> remove(@PathVariable UUID id, @PathVariable UUID entryId) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ResponseEntity.ok(ApiResponse.success(service.remove(tenant(), id, entryId, me(), today())));
    }

    @GetMapping("/{year}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Planned days against days worked for each plan entry of a year")
    public ResponseEntity<ApiResponse<YearView>> year(@PathVariable int year) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.year(tenant(), year)));
    }
}
