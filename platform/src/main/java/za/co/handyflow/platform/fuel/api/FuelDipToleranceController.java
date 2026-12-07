package za.co.handyflow.platform.fuel.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fuel.application.internal.FuelDipToleranceService;
import za.co.handyflow.platform.fuel.dto.DipToleranceDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** What counts as a normal difference between a dip and the book, and when a shortfall also goes by SMS. Needs the configuration permission. */
@RestController
@RequestMapping("/api/v1/fuel/dip-tolerance")
@RequiredArgsConstructor
@Tag(name = "Fuel Dip Tolerance", description = "Dip shortfall tolerance and SMS limit (none set by default)")
public class FuelDipToleranceController {

    private final FuelDipToleranceService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('FUEL_CONFIGURATION_MANAGE')")
    public ResponseEntity<ApiResponse<Setting>> get() {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('FUEL_CONFIGURATION_MANAGE')")
    public ResponseEntity<ApiResponse<Setting>> save(@Valid @RequestBody SaveRequest req) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(),
                req.toleranceLitres(), req.tolerancePct(), req.smsLitres(), req.smsPct())));
    }
}
