package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeProfitabilityService;
import za.co.handyflow.platform.creative.application.internal.CreativeOverviewService;
import za.co.handyflow.platform.creative.dto.OverviewResponse;
import za.co.handyflow.platform.creative.dto.ProfitabilityResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/creative/reports")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Profitability reports")
public class CreativeReportController {

    private final CreativeProfitabilityService profitability;
    private final CreativeOverviewService overviewService;
    private final FeatureGuard featureGuard;

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "The studio at a glance: late and stuck jobs, scope changes, retainers to invoice, and the last 90 days' margin")
    public ResponseEntity<ApiResponse<OverviewResponse>> overview() {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(overviewService.overview(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/profitability")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Revenue, cost and margin (excluding VAT) of jobs created in a period, by CLIENT, TYPE or JOB")
    public ResponseEntity<ApiResponse<ProfitabilityResponse>> profitability(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String groupBy) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(profitability.report(TenantContext.getTenantIdAsObject(), from, to, groupBy)));
    }
}
