package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditFindingInsightService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditFindingInsightService.*;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementAccess;
import za.co.handyflow.platform.internalaudit.application.internal.FindingInsightRules.Suggestion;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Finding insight", description = "Root-cause category, repeat findings and severity guidance")
public class AuditFindingInsightController {
    private final AuditFindingInsightService service;
    private final FeatureGuard featureGuard;
    private final EngagementAccess access;

    public record ClassifyRequest(String rootCauseCategory, UUID repeatOfFindingId) {}

    private <T> ResponseEntity<ApiResponse<T>> ok(T body) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/finding-guide")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The root-cause categories and what each severity level is meant to cover")
    public ResponseEntity<ApiResponse<Guide>> guide() { return ok(service.guide()); }

    @GetMapping("/finding-insights/summary")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "How many findings fall under each root cause, and how many repeat an earlier finding")
    public ResponseEntity<ApiResponse<Summary>> summary() { return ok(service.summary(TenantContext.getTenantIdAsObject())); }

    @GetMapping("/engagements/{id}/findings/similar")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Earlier findings whose title is close to this one. Suggestions only; a person confirms a repeat.")
    public ResponseEntity<ApiResponse<List<Suggestion>>> similar(@PathVariable UUID id, @RequestParam String title) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.similar(TenantContext.getTenantIdAsObject(), id, title));
    }

    @GetMapping("/engagements/{id}/finding-insights")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Root-cause category and repeat link of every finding of the engagement, by finding id")
    public ResponseEntity<ApiResponse<Map<UUID, Insight>>> forEngagement(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.require(id);
        return ok(service.forEngagement(TenantContext.getTenantIdAsObject(), id));
    }

    @GetMapping("/findings/{id}/insight")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<Insight>> insight(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ok(service.insight(TenantContext.getTenantIdAsObject(), id));
    }

    @PutMapping("/findings/{id}/insight")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_FINDING_MANAGE')")
    @Operation(summary = "Set the root-cause category and/or the earlier finding this repeats (null clears). Recorded on the audit trail.")
    public ResponseEntity<ApiResponse<Insight>> classify(@PathVariable UUID id, @RequestBody ClassifyRequest req) {
        featureGuard.requireModule("internal-audit");
        access.requireFor(EngagementAccess.Kind.FINDING, id);
        return ok(service.classify(TenantContext.getTenantIdAsObject(), id, req.rootCauseCategory(), req.repeatOfFindingId(), TenantContext.getCurrentUserId()));
    }
}
