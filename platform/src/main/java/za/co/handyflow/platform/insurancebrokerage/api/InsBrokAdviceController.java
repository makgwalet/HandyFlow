package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokAdviceService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokAdviceRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Needs and advice records. Anyone with a brokerage role can read; managers add. There is no edit or delete: a correction is a new entry. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokAdviceController {

    private final InsBrokAdviceService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/advice-records")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the needs and advice records for a client")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/advice-records")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a needs or advice record or a correction")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokAdviceRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Record added", service.create(TenantContext.getTenantIdAsObject(), r.clientId(), r.kind(), r.occurredOn(), r.policyId(),
                r.needsDiscussed(), r.coverConsidered(), r.adviceSummary(), r.clientDecision(), r.correctionOfId(), r.correctionNote(), TenantContext.getCurrentUserId())));
    }
}
