package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokPolicySplitService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokPolicySplitService.Line;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokSplitRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Sharing one policy's commission between advisers. Reading follows the policy's own access; changing it is for admins, as setting a client's adviser is. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage/policies/{id}/splits")
@RequiredArgsConstructor
@Tag(name = "Insurance Brokerage - Adviser splits")
public class InsBrokPolicySplitController {

    private final InsBrokPolicySplitService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "The advisers a policy's commission is shared between (empty when it is not split)")
    public ResponseEntity<ApiResponse<List<Line>>> get(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/versions")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Every version of a policy's split, oldest first, each with the date it starts from")
    public ResponseEntity<ApiResponse<List<InsBrokPolicySplitService.Version>>> versions(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.versions(TenantContext.getTenantIdAsObject(), id)));
    }

    @DeleteMapping
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Takes away the split version that starts on a date")
    public ResponseEntity<ApiResponse<List<InsBrokPolicySplitService.Version>>> remove(@PathVariable UUID id, @RequestParam java.time.LocalDate from) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Split removed", service.remove(TenantContext.getTenantIdAsObject(), id, from)));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets the split from a date (default today): whole percents that add up to 100, two to five advisers. An empty list means not split from that date. An earlier date restates reports from then. Changes only the by-adviser income report and the adviser statement")
    public ResponseEntity<ApiResponse<List<Line>>> set(@PathVariable UUID id, @RequestBody InsBrokSplitRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        List<Split> shares = req.shares() == null ? List.of() : req.shares().stream().map(s -> new Split(s.adviserUserId(), s.percent())).toList();
        return ResponseEntity.ok(ApiResponse.success("Split saved", service.set(TenantContext.getTenantIdAsObject(), id, req.effectiveFrom() == null ? java.time.LocalDate.now() : req.effectiveFrom(), shares)));
    }
}
