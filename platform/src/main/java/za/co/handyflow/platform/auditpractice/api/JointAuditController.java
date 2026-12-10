package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.JointAuditService;
import za.co.handyflow.platform.auditpractice.application.internal.JointAuditService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The record of a joint audit on an engagement. */
@RestController("auditPracticeJointAuditController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/joint-audit")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Joint audits")
public class JointAuditController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final JointAuditService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PutMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> arrangement(@PathVariable UUID id, @RequestBody ArrangementBody b) { return ok(service.setArrangement(tenant(), id, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/firms") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addFirm(@PathVariable UUID id, @RequestBody FirmBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Firm added", service.addFirm(tenant(), id, b))); }

    @DeleteMapping("/firms/{fid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> removeFirm(@PathVariable UUID id, @PathVariable UUID fid) { return ok(service.removeFirm(tenant(), id, fid)); }

    @PostMapping("/allocations") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addAllocation(@PathVariable UUID id, @RequestBody AllocationBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Added", service.addAllocation(tenant(), id, b))); }

    @DeleteMapping("/allocations/{aid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> removeAllocation(@PathVariable UUID id, @PathVariable UUID aid) { return ok(service.removeAllocation(tenant(), id, aid)); }

    @PostMapping("/cross-reviews") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addCrossReview(@PathVariable UUID id, @RequestBody CrossReviewBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Added", service.addCrossReview(tenant(), id, b))); }

    @PostMapping("/differences") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addDifference(@PathVariable UUID id, @RequestBody DifferenceBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Added", service.addDifference(tenant(), id, b, TenantContext.getCurrentUserId()))); }

    @PostMapping("/differences/{did}/close") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> closeDifference(@PathVariable UUID id, @PathVariable UUID did, @RequestBody ResolveBody b) { return ok(service.resolveDifference(tenant(), id, did, b)); }
}
