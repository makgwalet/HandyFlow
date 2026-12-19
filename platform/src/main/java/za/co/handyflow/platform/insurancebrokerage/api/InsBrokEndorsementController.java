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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokEndorsementService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokEndorsementMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokEndorsementRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Endorsements. Anyone with a brokerage role can read; managers record and move them. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokEndorsementController {

    private final InsBrokEndorsementService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/endorsements")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists endorsements, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/endorsement-policies")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the policies a change can be recorded against")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> policies() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.policyOptions(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/endorsements")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Records a mid-term change to a policy")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokEndorsementRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Change recorded", service.create(TenantContext.getTenantIdAsObject(), r.policyId(), r.endorsementType(),
                r.effectiveDate(), r.description(), r.premiumChange(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/endorsements/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a request that has not been submitted")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokEndorsementRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.endorsementType(), r.effectiveDate(), r.description(), r.premiumChange());
        return ResponseEntity.ok(ApiResponse.success("Change saved", null));
    }

    @PostMapping("/endorsements/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves an endorsement to the next step")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokEndorsementMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.insurerReference(), r.reason());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
