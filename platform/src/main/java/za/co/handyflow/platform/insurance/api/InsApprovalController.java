package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsApprovalService;
import za.co.handyflow.platform.insurance.dto.InsApprovalDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Requests to cancel a policy or lower a sum insured, waiting for a second person. */
@RestController
@RequestMapping("/api/v1/insurance/approvals")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Second-person approvals")
public class InsApprovalController {

    private final InsApprovalService service;
    private final FeatureGuard featureGuard;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<List<ApprovalResponse>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurance");
        return ok(service.list(TenantContext.getTenantIdAsObject(), status));
    }

    @GetMapping("/totals")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<Totals>> totals() {
        featureGuard.requireModule("insurance");
        return ok(service.totals(TenantContext.getTenantIdAsObject()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize(InsPermissions.APPROVE)
    public ResponseEntity<ApiResponse<ApprovalResponse>> approve(@PathVariable UUID id, @RequestBody(required = false) Decision body) {
        featureGuard.requireModule("insurance");
        return ok(service.approve(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.note()));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize(InsPermissions.APPROVE)
    public ResponseEntity<ApiResponse<ApprovalResponse>> reject(@PathVariable UUID id, @RequestBody(required = false) Decision body) {
        featureGuard.requireModule("insurance");
        return ok(service.reject(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.note()));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<ApprovalResponse>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.withdraw(TenantContext.getTenantIdAsObject(), id));
    }
}
