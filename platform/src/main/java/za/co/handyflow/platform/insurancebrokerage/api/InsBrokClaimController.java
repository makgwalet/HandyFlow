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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClaimService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokClaimMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokClaimRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The claims assistance log. Anyone with a brokerage role can read; managers log and move claims. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokClaimController {

    private final InsBrokClaimService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/claims")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists claims, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/claim-policies")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the policies a claim can be logged against")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> policies() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.policyOptions(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/claims")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Logs a claim against a policy")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokClaimRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Claim logged", service.create(TenantContext.getTenantIdAsObject(), r.policyId(), r.incidentDate(),
                r.description(), r.amountClaimed(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/claims/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a claim that has not been sent to the insurer")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokClaimRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.incidentDate(), r.description(), r.amountClaimed());
        return ResponseEntity.ok(ApiResponse.success("Claim saved", null));
    }

    @PostMapping("/claims/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves a claim to the next step")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokClaimMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.insurerReference(), r.amountSettled(), r.note());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
