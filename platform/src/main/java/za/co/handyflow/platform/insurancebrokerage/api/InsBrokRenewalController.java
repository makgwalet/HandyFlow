package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokRenewalService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokRenewalOutcomeRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokRenewalSettingsRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The renewals work list. Anyone with a brokerage role can read; managers record outcomes; admins set the look-ahead. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokRenewalController {

    private final InsBrokRenewalService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/renewals")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the policies due for renewal")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(defaultValue = "false") boolean openOnly) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), openOnly)));
    }

    @PostMapping("/renewals/{policyId}/outcome")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Records what happened at renewal")
    public ResponseEntity<ApiResponse<UUID>> outcome(@PathVariable UUID policyId, @RequestBody InsBrokRenewalOutcomeRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Outcome recorded", service.recordOutcome(TenantContext.getTenantIdAsObject(), policyId,
                req.outcome(), req.note(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/renewal-settings")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shows how far ahead policies appear on the renewals list")
    public ResponseEntity<ApiResponse<Map<String, Object>>> settings() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(Map.of("lookaheadDays", service.lookaheadDays(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/renewal-settings")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets how far ahead policies appear on the renewals list")
    public ResponseEntity<ApiResponse<Void>> saveSettings(@RequestBody InsBrokRenewalSettingsRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.setLookaheadDays(TenantContext.getTenantIdAsObject(), req.lookaheadDays(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
