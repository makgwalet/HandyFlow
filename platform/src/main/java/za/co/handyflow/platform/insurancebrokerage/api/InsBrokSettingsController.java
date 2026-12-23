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
                current()));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets the VAT rate and whether activation raises a client invoice")
    public ResponseEntity<ApiResponse<InsBrokSettingsResponse>> update(@Valid @RequestBody InsBrokSettingsRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        settingsService.update(TenantContext.getTenantIdAsObject(), req.vatRatePct(), req.clientInvoiceOnActivation(), req.adviserScopeOn(), req.creditOnCancel(),
                TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Settings saved", current()));
    }

    private InsBrokSettingsResponse current() {
        var tenant = TenantContext.getTenantIdAsObject();
        return new InsBrokSettingsResponse(settingsService.vatRatePct(tenant), settingsService.clientInvoiceOnActivation(tenant),
                settingsService.adviserScopeOn(tenant), settingsService.unassignedClients(tenant), settingsService.creditOnCancel(tenant));
    }
}
