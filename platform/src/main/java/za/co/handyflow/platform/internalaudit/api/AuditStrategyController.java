package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditStrategyService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditStrategyService.Detail;
import za.co.handyflow.platform.internalaudit.application.internal.AuditStrategyService.Strategy;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/strategy")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Multi-year strategy", description = "Where the audit function intends to look over several years, checked against the annual plans")
public class AuditStrategyController {
    private final AuditStrategyService service;
    private final FeatureGuard featureGuard;

    public record CreateRequest(String name, int startYear, int endYear, String objectives) {}
    public record UpdateRequest(String name, String objectives) {}
    public record CoverageRequest(String rationale) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static int year() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")).getYear(); }
    private ResponseEntity<ApiResponse<Detail>> ok(Detail d) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(d)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The strategies, newest first")
    public ResponseEntity<ApiResponse<List<Strategy>>> list() {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "One strategy with each audit area's years in it, the years in the annual plans, and what to look at")
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.detail(tenant(), id, year())); }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Start a draft strategy for up to five years")
    public ResponseEntity<ApiResponse<Detail>> create(@RequestBody CreateRequest req) { featureGuard.requireModule("internal-audit"); return ok(service.create(tenant(), req.name(), req.startYear(), req.endYear(), req.objectives(), me(), year())); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Change the name and objectives of a draft strategy")
    public ResponseEntity<ApiResponse<Detail>> update(@PathVariable UUID id, @RequestBody UpdateRequest req) { featureGuard.requireModule("internal-audit"); return ok(service.update(tenant(), id, req.name(), req.objectives(), me(), year())); }

    @PutMapping("/{id}/coverage/{universeEntryId}/{planYear}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Say that an audit area is to be covered in a year of a draft strategy")
    public ResponseEntity<ApiResponse<Detail>> setCoverage(@PathVariable UUID id, @PathVariable UUID universeEntryId, @PathVariable int planYear, @RequestBody(required = false) CoverageRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.setCoverage(tenant(), id, universeEntryId, planYear, req == null ? null : req.rationale(), year()));
    }

    @DeleteMapping("/{id}/coverage/{universeEntryId}/{planYear}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    public ResponseEntity<ApiResponse<Detail>> removeCoverage(@PathVariable UUID id, @PathVariable UUID universeEntryId, @PathVariable int planYear) {
        featureGuard.requireModule("internal-audit");
        return ok(service.removeCoverage(tenant(), id, universeEntryId, planYear, year()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Approve a strategy. Needs at least one area and year. After this it cannot be changed.")
    public ResponseEntity<ApiResponse<Detail>> approve(@PathVariable UUID id) { featureGuard.requireModule("internal-audit"); return ok(service.approve(tenant(), id, me(), year())); }
}
