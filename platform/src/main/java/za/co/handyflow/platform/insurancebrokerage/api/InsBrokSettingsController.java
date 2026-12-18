package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokSettingsService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokSettingsRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokSettingsResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/insurance-brokerage/settings")
@RequiredArgsConstructor
public class InsBrokSettingsController {

    private final InsBrokSettingsService settingsService;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Reads the brokerage settings")
    public ResponseEntity<ApiResponse<InsBrokSettingsResponse>> get() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(
                new InsBrokSettingsResponse(settingsService.vatRatePct(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets the VAT rate added to new commission invoices, 0 for none")
    public ResponseEntity<ApiResponse<InsBrokSettingsResponse>> update(@Valid @RequestBody InsBrokSettingsRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        BigDecimal rate = settingsService.updateVatRate(TenantContext.getTenantIdAsObject(), req.vatRatePct(),
                TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Settings saved", new InsBrokSettingsResponse(rate)));
    }
}
