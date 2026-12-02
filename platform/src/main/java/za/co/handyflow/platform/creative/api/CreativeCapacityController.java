package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeCapacityService;
import za.co.handyflow.platform.creative.dto.CapacityResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/creative/capacity")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Workload by person and week")
public class CreativeCapacityController {

    private final CreativeCapacityService capacity;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Estimated hours of open tasks per person, by the week each task is due (1 to 8 weeks from this Monday)")
    public ResponseEntity<ApiResponse<CapacityResponse>> get(@RequestParam(required = false) Integer weeks, @RequestParam(required = false) BigDecimal hoursPerWeek) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(capacity.report(TenantContext.getTenantIdAsObject(), weeks, hoursPerWeek)));
    }
}
