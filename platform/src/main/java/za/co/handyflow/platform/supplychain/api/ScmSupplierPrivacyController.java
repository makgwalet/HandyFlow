package za.co.handyflow.platform.supplychain.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.supplychain.application.internal.ScSupplierPrivacyRules;
import za.co.handyflow.platform.supplychain.application.internal.ScSupplierPrivacyService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** SC-7 (POPIA): the notice suppliers are shown, and the retention review. */
@RestController
@RequestMapping("/api/v1/supply-chain/privacy")
@RequiredArgsConstructor
@Tag(name = "Supply Chain supplier privacy")
public class ScmSupplierPrivacyController {

    private final FeatureGuard featureGuard;
    private final ScSupplierPrivacyService service;

    @ModelAttribute
    void requireSupplyChainModule() { featureGuard.requireModule("supply_chain"); }

    @GetMapping("/notice")
    @PreAuthorize("hasAuthority('SCM_READ')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> notice() {
        return ResponseEntity.ok(ApiResponse.success("Success", Map.of("notice", ScSupplierPrivacyRules.NOTICE, "defaultRetentionYears", ScSupplierPrivacyRules.DEFAULT_YEARS)));
    }

    @GetMapping("/due")
    @PreAuthorize("hasAnyAuthority('SCM_SUPPLIER_PRIVACY','SCM_ADMIN')")
    @Operation(summary = "Inactive suppliers not changed for N years whose contact details are still held")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> due(@RequestParam(defaultValue = "5") int years) {
        return ResponseEntity.ok(ApiResponse.success("Success", service.due(TenantContext.getTenantIdAsObject(), years)));
    }

    @PostMapping("/suppliers/{id}/anonymise")
    @PreAuthorize("hasAnyAuthority('SCM_SUPPLIER_PRIVACY','SCM_ADMIN')")
    @Operation(summary = "Remove an inactive supplier's contact person details (financial records stay)")
    public ResponseEntity<ApiResponse<Void>> anonymise(@PathVariable UUID id) {
        service.anonymise(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName());
        return ResponseEntity.ok(ApiResponse.success("Contact details removed", null));
    }
}
