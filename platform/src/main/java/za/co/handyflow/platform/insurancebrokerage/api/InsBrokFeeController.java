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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokFeeService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokFeeMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokFeeRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The client fees record. Anyone with a brokerage role can read; managers record fees and mark them paid or waived. Nothing is invoiced or posted. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokFeeController {

    private final InsBrokFeeService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/client-fees")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists client fees, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/clients/{clientId}/fee-policies")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists a client's policies a fee can be linked to")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> policies(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.clientPolicies(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/client-fees")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Records a fee charged to a client")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokFeeRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Fee recorded", service.create(TenantContext.getTenantIdAsObject(), r.clientId(), r.policyId(), r.feeTypeId(),
                r.amount(), r.chargedOn(), r.reference(), r.note(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/client-fees/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a fee that is still charged")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokFeeRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.amount(), r.chargedOn(), r.reference(), r.note());
        return ResponseEntity.ok(ApiResponse.success("Fee saved", null));
    }

    @PostMapping("/client-fees/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Marks a fee as paid or waived")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokFeeMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.paidOn(), r.reason());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
