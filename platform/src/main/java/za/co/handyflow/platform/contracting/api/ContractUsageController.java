package za.co.handyflow.platform.contracting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.contracting.application.internal.ContractFeatures;
import za.co.handyflow.platform.contracting.application.internal.ContractUsage;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules.Feature;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
@Tag(name = "Contract usage and features")
public class ContractUsageController {

    private final ContractUsage usage;
    private final ContractFeatures features;

    @GetMapping("/usage")
    @PreAuthorize("hasAuthority('CONTRACTS_ADMIN')")
    @Operation(summary = "What this organisation used each month: contracts made, signing requests, signatures, one-time codes")
    public ResponseEntity<ApiResponse<Map<LocalDate, Map<String, Long>>>> usage(@RequestParam(defaultValue = "6") int months) {
        return ResponseEntity.ok(ApiResponse.success("Success", usage.recent(TenantContext.getTenantIdAsObject(), months)));
    }

    @GetMapping("/features")
    @PreAuthorize("hasAnyAuthority('CONTRACTS_READ','CONTRACTS_TEMPLATES','CONTRACTS_MANAGE','CONTRACTS_ADMIN')")
    @Operation(summary = "Which optional contract features are switched on for this organisation")
    public ResponseEntity<ApiResponse<Map<Feature, Boolean>>> features() {
        return ResponseEntity.ok(ApiResponse.success("Success", features.all(TenantContext.getTenantIdAsObject())));
    }
}
